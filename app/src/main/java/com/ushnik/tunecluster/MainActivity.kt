package com.ushnik.tunecluster

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val authCodeState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleSpotifyRedirect(intent)
        setContent {
            TuneClusterTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    TuneClusterScreen(authCode = authCodeState.value)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSpotifyRedirect(intent)
    }

    private fun handleSpotifyRedirect(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "tunecluster" && uri.host == "callback") {
            authCodeState.value = uri.getQueryParameter("code")
        }
    }
}

@Composable
fun TuneClusterScreen(authCode: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val rawProfiles = remember { mutableStateOf(emptyList<TrackProfile>()) }
    val clusterCount = remember { mutableStateOf(4f) }
    val expandedClusterId = remember { mutableStateOf<Int?>(null) }
    val selectedMoodFilter = remember { mutableStateOf("All Vibes") }
    val aiClusterTitles = remember { mutableStateOf(emptyMap<Int, String>()) }
    val isSpotifyConnected = remember { mutableStateOf(false) }
    val isLoading = remember { mutableStateOf(false) }
    val statusText = remember { mutableStateOf("Connect Spotify or import JSON history to cluster your music.") }

    val moodOptions = listOf("All Vibes", "Metal & Rock", "Lo-Fi & Chill", "Sad & Acoustic", "Fun & Party")

    val clusteredGroups = remember(rawProfiles.value, clusterCount.value, selectedMoodFilter.value) {
        val filtered = rawProfiles.value.filter { track ->
            if (track.features.size < 9 || selectedMoodFilter.value == "All Vibes") true
            else when (selectedMoodFilter.value) {
                "Metal & Rock" -> track.features[4] > 0.1 || track.features[5] > 0.1
                "Lo-Fi & Chill" -> track.features[6] > 0.1
                "Sad & Acoustic" -> track.features[7] > 0.1
                "Fun & Party" -> track.features[8] > 0.1
                else -> true
            }
        }

        val tracks = filtered.map { it.copy(features = it.features.copyOf()) }
        if (tracks.isEmpty()) emptyMap()
        else {
            val k = clusterCount.value.roundToInt().coerceAtMost(tracks.size)
            KMeansClusterer.clusterTracks(tracks, k = k)
                .groupBy { it.clusterId }
                .toSortedMap()
        }
    }

    LaunchedEffect(clusteredGroups) {
        if (clusteredGroups.isNotEmpty()) {
            aiClusterTitles.value = MoodAiEngine.generateGeminiClusterNames(clusteredGroups)
        }
    }

    LaunchedEffect(authCode) {
        if (!authCode.isNullOrEmpty() && !isSpotifyConnected.value) {
            isLoading.value = true
            statusText.value = "Analyzing genres & moods from Spotify..."
            val success = SpotifyApiManager.exchangeCodeForToken(context, authCode)
            if (success) {
                isSpotifyConnected.value = true
                val topTracks = SpotifyApiManager.fetchTopTracks()
                rawProfiles.value = topTracks
                statusText.value = "AI clustered ${topTracks.size} tracks by mood & genre"
            } else {
                statusText.value = "Spotify login failed. Try tapping Login Spotify once."
            }
            isLoading.value = false
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val jsonString = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() }
            if (!jsonString.isNullOrEmpty()) {
                val type = object : TypeToken<List<RawPlayRecord>>() {}.type
                val records: List<RawPlayRecord> = Gson().fromJson(jsonString, type)
                val grouped = records
                    .filter { r -> !r.trackName.isNullOrBlank() && !r.artistName.isNullOrBlank() }
                    .groupBy { r -> "${r.trackName} — ${r.artistName}" }
                val maxPlays = (grouped.maxOfOrNull { g -> g.value.size } ?: 1).toDouble()

                rawProfiles.value = grouped.map { (_, plays) ->
                    val first = plays.first()
                    val playNorm = plays.size / maxPlays
                    val skipRatio = plays.count { p -> p.skipped == true }.toDouble() / plays.size
                    val avgMinNorm = (plays.map { p -> p.msPlayed }.average() / 300_000.0).coerceIn(0.0, 1.0)

                    TrackProfile(
                        trackName = first.trackName!!,
                        artistName = first.artistName!!,
                        playCount = plays.size,
                        features = MoodAiEngine.buildAiFeatureVector(
                            playNorm, 1.0 - skipRatio, 0.0, avgMinNorm, emptyList(), first.trackName!!, first.artistName!!
                        )
                    )
                }.filter { p -> p.playCount >= 2 }

                statusText.value = "Loaded ${rawProfiles.value.size} tracks from JSON"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Gradient Hero Header matching the Neon Green + Purple App Logo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF143524),
                            Color(0xFF1A1829),
                            Color(0xFF2B1942)
                        )
                    )
                )
                .padding(16.dp)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "TuneCluster AI",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (isSpotifyConnected.value) NeonGreen.copy(alpha = 0.18f) else ElectricPurple.copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = if (isSpotifyConnected.value) "● LIVE" else "● OFFLINE",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSpotifyConnected.value) NeonGreen else Color(0xFFD8B4FE)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = statusText.value,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFD1D5DB)
                )
                Spacer(modifier = Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = !isLoading.value,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonGreen,
                            contentColor = Color(0xFF05200E)
                        ),
                        onClick = {
                            if (isSpotifyConnected.value) {
                                scope.launch {
                                    isLoading.value = true
                                    val topTracks = SpotifyApiManager.fetchTopTracks()
                                    rawProfiles.value = topTracks
                                    statusText.value = "Refreshed ${topTracks.size} Top Tracks"
                                    isLoading.value = false
                                }
                            } else {
                                SpotifyApiManager.launchLogin(context)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (isSpotifyConnected.value) "Refresh Spotify" else "Login Spotify",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        enabled = !isLoading.value,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ElectricPurple.copy(alpha = 0.7f)),
                        onClick = { filePicker.launch(arrayOf("application/json")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Import JSON", color = Color(0xFFE9D5FF), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (rawProfiles.value.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(moodOptions.size) { idx ->
                    val mood = moodOptions[idx]
                    val selected = selectedMoodFilter.value == mood
                    FilterChip(
                        selected = selected,
                        onClick = { selectedMoodFilter.value = mood },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonGreen.copy(alpha = 0.2f),
                            selectedLabelColor = NeonGreen,
                            containerColor = CardSurface,
                            labelColor = Color(0xFF9CA3AF)
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            selectedBorderColor = NeonGreen,
                            borderColor = Color(0xFF2D2D44)
                        ),
                        label = { Text(mood, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Cluster Density",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(0xFFD1D5DB)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ElectricPurple.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = "K = ${clusterCount.value.roundToInt()}",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD8B4FE)
                    )
                }
            }

            Slider(
                value = clusterCount.value,
                onValueChange = { clusterCount.value = it },
                valueRange = 2f..6f,
                steps = 3,
                colors = SliderDefaults.colors(
                    thumbColor = NeonGreen,
                    activeTrackColor = NeonGreen,
                    inactiveTrackColor = CardSurfaceAlt
                )
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            clusteredGroups.forEach { (clusterId, tracks) ->
                item {
                    val accent = ClusterAccentColors[clusterId % ClusterAccentColors.size]
                    val isExpanded = expandedClusterId.value == clusterId
                    val title = aiClusterTitles.value[clusterId]
                        ?: MoodAiEngine.generateLocalVibeLabel(clusterId, tracks)
                    val topGenres = tracks.flatMap { it.genres }
                        .groupingBy { it }.eachCount()
                        .entries.sortedByDescending { it.value }
                        .take(3).joinToString(" • ") { it.key }
                    val sortedTracks = tracks.sortedByDescending { it.playCount }
                    val shownTracks = if (isExpanded) sortedTracks else sortedTracks.take(4)

                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = CardSurface),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                            .clickable { expandedClusterId.value = if (isExpanded) null else clusterId }
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    if (topGenres.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = topGenres.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = accent
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${tracks.size} tracks • Tap to ${if (isExpanded) "collapse" else "expand"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (isSpotifyConnected.value) {
                                    Button(
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent.copy(alpha = 0.2f),
                                            contentColor = accent
                                        ),
                                        onClick = {
                                            scope.launch {
                                                val result = SpotifyApiManager.exportClusterToPlaylist("TuneCluster: $title", tracks)
                                                val message = result.getOrElse { err -> err.message ?: "Export failed" }
                                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    ) {
                                        Text("Save", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = Color(0xFF26263A))
                            Spacer(modifier = Modifier.height(8.dp))

                            shownTracks.forEachIndexed { idx, track ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = accent.copy(alpha = 0.15f),
                                        modifier = Modifier.width(28.dp)
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                            modifier = Modifier.padding(vertical = 2.dp, horizontal = 6.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.trackName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = track.artistName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}