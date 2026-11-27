package fr.swann.swannp3.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Library {

    val audioPermission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, audioPermission) == PackageManager.PERMISSION_GRANTED

    private fun clean(s: String?): String =
        if (s.isNullOrBlank() || s == "<unknown>") "" else s

    suspend fun loadAll(ctx: Context): List<Track> = withContext(Dispatchers.IO) {
        if (!hasPermission(ctx)) return@withContext emptyList()
        val cols = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.TRACK,
        )
        if (Build.VERSION.SDK_INT >= 30) cols += MediaStore.Audio.Media.BITRATE
        val out = ArrayList<Track>()
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        ctx.contentResolver.query(
            base, cols.toTypedArray(),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null,
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val iPath = c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val iBr = if (Build.VERSION.SDK_INT >= 30) c.getColumnIndex(MediaStore.Audio.Media.BITRATE) else -1
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val dur = c.getLong(iDur)
                val size = c.getLong(iSize)
                var br = if (iBr >= 0 && !c.isNull(iBr)) (c.getLong(iBr) / 1000).toInt() else 0
                if (br <= 0 && dur > 0) br = (size * 8 / dur).toInt()
                val name = c.getString(iName) ?: ""
                out += Track(
                    uri = ContentUris.withAppendedId(base, id).toString(),
                    title = clean(c.getString(iTitle)).ifBlank { name.substringBeforeLast('.') },
                    artist = clean(c.getString(iArtist)),
                    album = clean(c.getString(iAlbum)),
                    durationMs = dur,
                    bitrateKbps = br,
                    folder = (c.getString(iPath) ?: "").trimEnd('/'),
                    fileName = name,
                    albumId = c.getLong(iAlbumId),
                    trackNo = c.getInt(iTrack),
                )
            }
        }
        out.sortedWith(
            compareBy<Track>({ it.artist.lowercase() }, { it.album.lowercase() }, { it.trackNo }, { it.title.lowercase() })
        )
    }

    /** Morceau choisi via le sélecteur de fichiers Android. */
    suspend fun fromDocument(ctx: Context, uri: Uri): Track? = withContext(Dispatchers.IO) {
        runCatching {
            var name = uri.lastPathSegment ?: "fichier"
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0) ?: name
            }
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val br = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L) / 1000
                Track(
                    uri = uri.toString(),
                    title = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)).ifBlank { name.substringBeforeLast('.') },
                    artist = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)),
                    album = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)),
                    durationMs = dur,
                    bitrateKbps = br.toInt(),
                    folder = "Fichiers",
                    fileName = name,
                )
            } finally {
                r.release()
            }
        }.getOrNull()
    }
}
