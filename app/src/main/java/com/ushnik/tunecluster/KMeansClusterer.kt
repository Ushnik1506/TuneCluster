package com.ushnik.tunecluster

import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

object KMeansClusterer {

    fun clusterTracks(tracks: List<TrackProfile>, k: Int = 4, maxIterations: Int = 50): List<TrackProfile> {
        if (tracks.size < k) return tracks

        val dim = tracks.first().features.size
        val centroids = tracks.shuffled(Random(42)).take(k).map { it.features.copyOf() }.toMutableList()

        repeat(maxIterations) {
            var changed = false

            for (track in tracks) {
                val nearest = centroids.indices.minByOrNull { idx ->
                    euclideanDistance(track.features, centroids[idx])
                } ?: 0
                if (track.clusterId != nearest) {
                    track.clusterId = nearest
                    changed = true
                }
            }

            if (!changed) return@repeat

            for (c in 0 until k) {
                val members = tracks.filter { it.clusterId == c }
                if (members.isNotEmpty()) {
                    val newCentroid = DoubleArray(dim)
                    for (m in members) {
                        for (d in 0 until dim) newCentroid[d] += m.features[d]
                    }
                    for (d in 0 until dim) newCentroid[d] /= members.size
                    centroids[c] = newCentroid
                }
            }
        }
        return tracks
    }

    private fun euclideanDistance(a: DoubleArray, b: DoubleArray): Double {
        var sum = 0.0
        for (i in a.indices) sum += (a[i] - b[i]).pow(2)
        return sqrt(sum)
    }

    fun getClusterLabel(
        clusterId: Int,
        members: List<TrackProfile>,
        allTracks: List<TrackProfile>
    ): String {
        if (members.isEmpty() || allTracks.isEmpty()) return "Cluster ${clusterId + 1}"

        // Global averages across all loaded tracks
        val globalF0 = allTracks.map { it.features[0] }.average() // Rank / Play Frequency
        val globalF1 = allTracks.map { it.features[1] }.average() // Popularity / Skip Ratio
        val globalF2 = allTracks.map { it.features[2] }.average() // Explicit / Late-Night Ratio
        val globalF3 = allTracks.map { it.features[3] }.average() // Track Duration

        // Relative delta of this cluster's centroid vs overall taste
        val d0 = members.map { it.features[0] }.average() - globalF0
        val d1 = members.map { it.features[1] }.average() - globalF1
        val d2 = members.map { it.features[2] }.average() - globalF2
        val d3 = members.map { it.features[3] }.average() - globalF3

        val mood = when {
            d0 > 0.08 && d1 > 0.04 -> "🔥 Top Mainstream Anthems"
            d0 > 0.05 && d3 > 0.05 -> "🎸 Extended Favorites & Epics"
            d2 > 0.15 -> "⚡ Raw, Explicit & High-Energy"
            d1 < -0.08 && d3 > 0.04 -> "🌙 Mellow & Long-Form Cuts"
            d1 < -0.06 -> "💎 Indie & Under-the-Radar Gems"
            d3 < -0.06 -> "⚡ Quick Hits & Upbeat Grooves"
            else -> "🎧 Core Rotation & Steady Vibes"
        }
        return "Cluster ${clusterId + 1}: $mood"
    }
}