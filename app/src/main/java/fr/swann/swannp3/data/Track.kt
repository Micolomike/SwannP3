package fr.swann.swannp3.data

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONArray
import org.json.JSONObject

data class Track(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val bitrateKbps: Int,
    val folder: String,
    val fileName: String,
    val albumId: Long = -1,
    val trackNo: Int = 0,
) {
    val displayName: String
        get() = if (artist.isBlank()) title else "$artist - $title"

    fun toMediaItem(): MediaItem {
        val u = Uri.parse(uri)
        val extras = Bundle().apply {
            putLong(K_DUR, durationMs)
            putInt(K_BR, bitrateKbps)
            putString(K_FOLDER, folder)
            putString(K_FILE, fileName)
            putLong(K_ALBUM_ID, albumId)
            putInt(K_TRACK, trackNo)
        }
        val md = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifBlank { null })
            .setAlbumTitle(album.ifBlank { null })
            .setExtras(extras)
        if (albumId > 0) md.setArtworkUri(Uri.parse("content://media/external/audio/albumart/$albumId"))
        return MediaItem.Builder()
            .setMediaId(uri)
            .setUri(u)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(u).build())
            .setMediaMetadata(md.build())
            .build()
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("u", uri); put("t", title); put("a", artist); put("al", album)
        put("d", durationMs); put("br", bitrateKbps); put("fo", folder); put("fi", fileName)
        put("ai", albumId); put("tn", trackNo)
    }

    companion object {
        private const val K_DUR = "sp3_dur"
        private const val K_BR = "sp3_br"
        private const val K_FOLDER = "sp3_folder"
        private const val K_FILE = "sp3_file"
        private const val K_ALBUM_ID = "sp3_album_id"
        private const val K_TRACK = "sp3_track"

        fun fromMediaItem(item: MediaItem): Track {
            val md = item.mediaMetadata
            val ex = md.extras
            val file = ex?.getString(K_FILE) ?: ""
            return Track(
                uri = item.mediaId,
                title = md.title?.toString() ?: file.ifBlank { "Sans titre" },
                artist = md.artist?.toString() ?: "",
                album = md.albumTitle?.toString() ?: "",
                durationMs = ex?.getLong(K_DUR) ?: 0L,
                bitrateKbps = ex?.getInt(K_BR) ?: 0,
                folder = ex?.getString(K_FOLDER) ?: "",
                fileName = file,
                albumId = ex?.getLong(K_ALBUM_ID, -1L) ?: -1L,
                trackNo = ex?.getInt(K_TRACK) ?: 0,
            )
        }

        fun fromJson(o: JSONObject) = Track(
            uri = o.optString("u"),
            title = o.optString("t", "Sans titre"),
            artist = o.optString("a"),
            album = o.optString("al"),
            durationMs = o.optLong("d"),
            bitrateKbps = o.optInt("br"),
            folder = o.optString("fo"),
            fileName = o.optString("fi"),
            albumId = o.optLong("ai", -1L),
            trackNo = o.optInt("tn"),
        )

        fun listToJson(list: List<Track>): String =
            JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(s: String): List<Track> {
            val a = JSONArray(s)
            return List(a.length()) { fromJson(a.getJSONObject(it)) }.filter { it.uri.isNotBlank() }
        }
    }
}

fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
