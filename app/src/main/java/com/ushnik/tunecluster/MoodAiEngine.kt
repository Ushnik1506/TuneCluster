package com.ushnik.tunecluster

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

object MoodAiEngine {
    // Optional: Paste a free key from aistudio.google.com for Gemini AI playlist names
    const val GEMINI_API_KEY = ""

    private val client = OkHttpClient()
    private val gson = Gson()

    private val metalHardRockTerms = listOf(
        "metal", "hard rock", "nu metal", "grunge", "punk", "heavy", "thrash",
        "linkin park", "guns n' roses", "dream theater", "green day", "bring me the horizon",
        "metallica", "slipknot", "system of a down", "nirvana", "avenged sevenfold",
        "disturbed", "korn", "deftones", "iron maiden", "black sabbath", "ac/dc", "foo fighters"
    )

    private val classicRockTerms = listOf(
        "classic rock", "album rock", "psychedelic", "blues rock", "progressive rock", "soft rock",
        "chuck berry", "enigma", "pink floyd", "led zeppelin", "queen", "the beatles",
        "rolling stones", "dire straits", "eagles", "fleetwood mac", "the doors", "deep purple",
        "aerosmith", "bon jovi", "u2", "coldplay", "the verve", "rascal flatts"
    )

    private val lofiChillTerms = listOf(
        "lo-fi", "lofi", "chill", "ambient", "instrumental", "study", "downtempo", "jazz",
        "nujabes", "aruarian", "akano", "synthwave", "vaporwave", "beats", "sleep", "piano",
        "meditation", "calm", "rain", "acoustic instrumental", "joji", "keshi"
    )

    private val sadSoulfulTerms = listOf(
        "sad", "acoustic", "ghazal", "melancholy", "ballad", "singer-songwriter", "soul", "sufi",
        "jagjit singh", "arijit singh", "pritam", "anupam roy", "bayaan", "benson boone",
        "faridi", "qawwali", "tanhai", "judai", "dard", "ishq", "yaad", "broken", "tears", "lonely"
    )

    private val funPartyTerms = listOf(
        "pop", "dance", "edm", "hip hop", "rap", "party", "bollywood", "desi", "funk", "house",
        "zedd", "shakira", "burna boy", "nightcore", "arc north", "valorant", "remix", "club",
        "dua lipa", "weeknd", "ed sheeran", "imagine dragons", "badshah", "diljit", "bhangra"
    )

    fun inferVibeTags(artistName: String, trackName: String, spotifyGenres: List<String>): List<String> {
        val text = "${artistName.lowercase()} ${trackName.lowercase()} ${spotifyGenres.joinToString(" ").lowercase()}"
        val tags = mutableListOf<String>()

        if (matchesAny(text, metalHardRockTerms)) tags.add("hard rock / metal")
        if (matchesAny(text, classicRockTerms)) tags.add("classic rock")
        if (matchesAny(text, lofiChillTerms)) tags.add("lo-fi / chill")
        if (matchesAny(text, sadSoulfulTerms)) tags.add("soulful / acoustic")
        if (matchesAny(text, funPartyTerms)) tags.add("upbeat / pop")

        return tags.distinct()
    }

    private fun matchesAny(text: String, terms: List<String>): Boolean {
        return terms.any { term ->
            val regex = Regex("\\b${Regex.escape(term)}\\b")
            regex.containsMatchIn(text)
        }
    }

    fun buildAiFeatureVector(
        rankScore: Double,
        popularity: Double,
        explicit: Double,
        durationNorm: Double,
        genres: List<String>,
        trackName: String,
        artistName: String = ""
    ): DoubleArray {
        val text = "${artistName.lowercase()} ${trackName.lowercase()} ${genres.joinToString(" ").lowercase()}"

        fun score(terms: List<String>): Double {
            val hits = terms.count { term ->
                Regex("\\b${Regex.escape(term)}\\b").containsMatchIn(text)
            }
            return (hits * 0.65).coerceAtMost(1.0)
        }

        return doubleArrayOf(
            rankScore,
            popularity,
            explicit * 0.8,
            durationNorm,
            score(metalHardRockTerms) * 1.5,
            score(classicRockTerms) * 1.5,
            score(lofiChillTerms) * 1.5,
            score(sadSoulfulTerms) * 1.5,
            score(funPartyTerms) * 1.5
        )
    }

    fun generateLocalVibeLabel(clusterId: Int, members: List<TrackProfile>): String {
        if (members.isEmpty() || members.first().features.size < 9) {
            return "Cluster ${clusterId + 1}: Mixed Rotation"
        }

        val avgMetal = members.map { it.features[4] }.average()
        val avgClassic = members.map { it.features[5] }.average()
        val avgLofi = members.map { it.features[6] }.average()
        val avgSad = members.map { it.features[7] }.average()
        val avgFun = members.map { it.features[8] }.average()
        val avgDuration = members.map { it.features[3] }.average()
        val avgPop = members.map { it.features[1] }.average()

        val scores = listOf(
            "🤘 Metal & Hard Rock Surge" to avgMetal,
            "🎸 Classic Rock & Timeless Riffs" to avgClassic,
            "🎧 Lo-Fi, Chill & Instrumental" to avgLofi,
            "🌧️ Sad, Acoustic & Soulful Cuts" to avgSad,
            "🎉 Fun, Upbeat & Pop Anthems" to avgFun
        )

        val best = scores.maxByOrNull { it.second }
        val moodTitle = when {
            best != null && best.second >= 0.12 -> best.first
            avgDuration > 0.75 -> "🎼 Extended Epics & Deep Cuts"
            avgPop > 0.65 -> "🔥 Mainstream Crowd-Pleasers"
            else -> "💎 Indie & Eclectic Gems"
        }
        return "Cluster ${clusterId + 1}: $moodTitle"
    }

    suspend fun generateGeminiClusterNames(
        clusters: Map<Int, List<TrackProfile>>
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        if (GEMINI_API_KEY.isBlank() || clusters.isEmpty()) return@withContext emptyMap()

        runCatching {
            val promptBuilder = StringBuilder(
                "You are an expert music curator AI. Analyze each song cluster below (tracks, artists, and vibe tags) " +
                        "and give each cluster a short, catchy mood/genre playlist title with 1 emoji (max 6 words per title). " +
                        "Return ONLY valid JSON mapping cluster ID string to title string, like {\"0\": \"Title A\", \"1\": \"Title B\"}.\n\n"
            )

            clusters.forEach { (id, tracks) ->
                val sample = tracks.take(8).joinToString("; ") { t ->
                    val g = if (t.genres.isNotEmpty()) " [${t.genres.joinToString(", ")}]" else ""
                    "${t.trackName} by ${t.artistName}$g"
                }
                promptBuilder.append("Cluster $id: $sample\n")
            }

            val payload = JsonObject().apply {
                add("contents", JsonArray().apply {
                    add(JsonObject().apply {
                        add("parts", JsonArray().apply {
                            add(JsonObject().apply {
                                addProperty("text", promptBuilder.toString())
                            })
                        })
                    })
                })
            }

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$GEMINI_API_KEY")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { res ->
                val body = res.body?.string() ?: return@withContext emptyMap()
                if (!res.isSuccessful) return@withContext emptyMap()

                val root = gson.fromJson(body, JsonObject::class.java)
                val rawText = root.getAsJsonArray("candidates")
                    ?.get(0)?.asJsonObject
                    ?.getAsJsonObject("content")
                    ?.getAsJsonArray("parts")
                    ?.get(0)?.asJsonObject
                    ?.get("text")?.asString ?: return@withContext emptyMap()

                val cleanJson = rawText.substringAfter("{").substringBeforeLast("}").let { "{$it}" }
                val parsed = gson.fromJson(cleanJson, JsonObject::class.java)

                val resultMap = LinkedHashMap<Int, String>()
                for (id in clusters.keys) {
                    val title = parsed.get(id.toString())?.asString
                    if (!title.isNullOrBlank()) {
                        resultMap[id] = "Cluster ${id + 1}: $title"
                    }
                }
                resultMap
            }
        }.getOrDefault(emptyMap())
    }
}