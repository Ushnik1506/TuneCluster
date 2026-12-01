package com.ushnik.tunecluster

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.security.SecureRandom

object SpotifyApiManager {
    const val CLIENT_ID = "YOUR_SPOTIFY_CLIENT_ID"
    const val REDIRECT_URI = "tunecluster://callback"
    private const val SCOPES =
        "user-top-read user-read-recently-played playlist-modify-public playlist-modify-private"

    private val client = OkHttpClient()
    private val gson = Gson()
    var accessToken: String? = null

    fun launchLogin(context: Context) {
        val bytes = ByteArray(64)
        SecureRandom().nextBytes(bytes)
        val verifier =
            Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        context.getSharedPreferences("spotify_auth", Context.MODE_PRIVATE)
            .edit()
            .putString("code_verifier", verifier)
            .apply()

        val digest =
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge =
            Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        val authUri = Uri.Builder()
            .scheme("https")
            .authority("accounts.spotify.com")
            .appendPath("authorize")
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("show_dialog", "true")
            .build()

        CustomTabsIntent.Builder().build().launchUrl(context, authUri)
    }

    suspend fun exchangeCodeForToken(context: Context, code: String): Boolean =
        withContext(Dispatchers.IO) {
            val verifier = context.getSharedPreferences("spotify_auth", Context.MODE_PRIVATE)
                .getString("code_verifier", "") ?: ""

            val body = FormBody.Builder()
                .add("client_id", CLIENT_ID)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", verifier)
                .build()

            val request = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                val responseStr = response.body?.string()
                if (!response.isSuccessful) {
                    Log.e("SpotifyAuth", "Token error ${response.code}: $responseStr")
                    return@withContext false
                }
                val json = gson.fromJson(responseStr, JsonObject::class.java)
                accessToken = json.get("access_token")?.asString
                accessToken != null
            }
        }

    suspend fun fetchTopTracks(timeRange: String = "medium_term"): List<TrackProfile> = withContext(Dispatchers.IO) {
        val token = accessToken ?: return@withContext emptyList()
        runCatching {
            val request = Request.Builder()
                .url("https://api.spotify.com/v1/me/top/tracks?limit=50&time_range=$timeRange")
                .addHeader("Authorization", "Bearer $token")
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string()
                if (!response.isSuccessful || bodyStr.isNullOrEmpty()) {
                    Log.e("SpotifyAPI", "Top tracks error ${response.code}: $bodyStr")
                    return@withContext emptyList()
                }
                val root = gson.fromJson(bodyStr, JsonObject::class.java)
                val items = root.getAsJsonArray("items") ?: return@withContext emptyList()

                items.mapIndexedNotNull { index, element ->
                    val obj = element.takeIf { it.isJsonObject }?.asJsonObject
                        ?: return@mapIndexedNotNull null
                    val name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString
                        ?: return@mapIndexedNotNull null
                    val uri = obj.get("uri")?.takeIf { !it.isJsonNull }?.asString

                    val artistObjs = obj.getAsJsonArray("artists")?.mapNotNull { it.asJsonObject }.orEmpty()
                    val artists = artistObjs.mapNotNull { it.get("name")?.takeIf { n -> !n.isJsonNull }?.asString }
                        .joinToString(", ").ifEmpty { "Unknown Artist" }
                    val artistIds = artistObjs.mapNotNull { it.get("id")?.takeIf { id -> !id.isJsonNull }?.asString }

                    val popularity = (obj.get("popularity")?.takeIf { !it.isJsonNull }?.asDouble ?: 50.0) / 100.0
                    val explicit = if (obj.get("explicit")?.takeIf { !it.isJsonNull }?.asBoolean == true) 1.0 else 0.0
                    val durationMs = obj.get("duration_ms")?.takeIf { !it.isJsonNull }?.asDouble ?: 180_000.0
                    val durationNorm = (durationMs / 300_000.0).coerceIn(0.0, 1.0)
                    val rankScore = 1.0 - (index / 50.0)

                    val inferredTags = MoodAiEngine.inferVibeTags(artists, name, emptyList())

                    TrackProfile(
                        trackName = name,
                        artistName = artists,
                        playCount = 50 - index,
                        spotifyUri = uri,
                        artistIds = artistIds,
                        genres = inferredTags,
                        features = MoodAiEngine.buildAiFeatureVector(
                            rankScore, popularity, explicit, durationNorm, inferredTags, name, artists
                        )
                    )
                }
            }
        }.onFailure { e ->
            Log.e("SpotifyAPI", "Crash prevented in fetchTopTracks", e)
        }.getOrDefault(emptyList())
    }

    suspend fun exportClusterToPlaylist(
        playlistName: String,
        tracks: List<TrackProfile>
    ): Result<String> = withContext(Dispatchers.IO) {
        val token = accessToken ?: return@withContext Result.failure(Exception("Not logged in"))
        val uris = tracks.mapNotNull { it.spotifyUri }
        if (uris.isEmpty()) {
            return@withContext Result.failure(Exception("No Spotify track URIs found"))
        }

        runCatching {
            val createBody = JsonObject().apply {
                addProperty("name", playlistName)
                addProperty("description", "Generated by TuneCluster AI")
                addProperty("public", false)
            }
            val createReq = Request.Builder()
                .url("https://api.spotify.com/v1/me/playlists")
                .addHeader("Authorization", "Bearer $token")
                .post(createBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val playlistId = client.newCall(createReq).execute().use { res ->
                val body = res.body?.string()
                if (!res.isSuccessful || body.isNullOrEmpty()) {
                    throw Exception("Create failed ${res.code}: $body")
                }
                gson.fromJson(body, JsonObject::class.java).get("id")?.asString
            } ?: throw Exception("Could not read new playlist ID")

            val addJson = gson.toJson(mapOf("uris" to uris))
            val itemsReq = Request.Builder()
                .url("https://api.spotify.com/v1/playlists/$playlistId/items")
                .addHeader("Authorization", "Bearer $token")
                .post(addJson.toRequestBody("application/json".toMediaType()))
                .build()

            val addedToItems = client.newCall(itemsReq).execute().use { res ->
                when {
                    res.isSuccessful -> true
                    res.code == 404 -> false
                    else -> throw Exception("Add items failed ${res.code}: ${res.body?.string()}")
                }
            }

            if (!addedToItems) {
                val legacyTracksReq = Request.Builder()
                    .url("https://api.spotify.com/v1/playlists/$playlistId/tracks")
                    .addHeader("Authorization", "Bearer $token")
                    .post(addJson.toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(legacyTracksReq).execute().use { res ->
                    if (!res.isSuccessful) {
                        throw Exception("Add tracks failed ${res.code}: ${res.body?.string()}")
                    }
                }
            }

            "Saved '$playlistName' to Spotify!"
        }.onFailure { e ->
            Log.e("SpotifyAPI", "Playlist export error", e)
        }
    }
}