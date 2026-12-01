package com.ushnik.tunecluster

import com.google.gson.annotations.SerializedName

data class RawPlayRecord(
    @SerializedName("ts") val timestamp: String?,
    @SerializedName("ms_played") val msPlayed: Long = 0,
    @SerializedName("master_metadata_track_name") val trackName: String?,
    @SerializedName("master_metadata_album_artist_name") val artistName: String?,
    @SerializedName("skipped") val skipped: Boolean? = false
)

data class TrackProfile(
    val trackName: String,
    val artistName: String,
    val playCount: Int,
    var features: DoubleArray,
    val spotifyUri: String? = null,
    val artistIds: List<String> = emptyList(),
    var genres: List<String> = emptyList(),
    var clusterId: Int = -1
)