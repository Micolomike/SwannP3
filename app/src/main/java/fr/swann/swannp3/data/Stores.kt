package fr.swann.swannp3.data

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

object Prefs {
    fun state(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("state", Context.MODE_PRIVATE)
}

private fun writeAtomic(target: File, text: String) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, target.name + ".tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(target)) {
        target.delete()
        tmp.renameTo(target)
    }
}

/** File de lecture courante, restaurée au redémarrage du service. */
object QueueStore {
    data class Saved(val tracks: List<Track>, val index: Int, val positionMs: Long)

    private fun file(ctx: Context) = File(ctx.filesDir, "queue.json")

    fun load(ctx: Context): Saved {
        val f = file(ctx)
        val tracks = if (f.exists()) runCatching { Track.listFromJson(f.readText()) }.getOrDefault(emptyList()) else emptyList()
        val p = Prefs.state(ctx)
        val idx = p.getInt("q_index", 0).coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        return Saved(tracks, idx, p.getLong("q_pos", 0L).coerceAtLeast(0L))
    }

    fun saveTracks(ctx: Context, tracks: List<Track>) {
        runCatching { writeAtomic(file(ctx), Track.listToJson(tracks)) }
    }

    fun saveState(ctx: Context, index: Int, positionMs: Long) {
        Prefs.state(ctx).edit().putInt("q_index", index.coerceAtLeast(0)).putLong("q_pos", positionMs.coerceAtLeast(0L)).apply()
    }
}

/** Playlists enregistrées par l'utilisateur (bouton LISTE). */
object PlaylistStore {
    private fun dir(ctx: Context) = File(ctx.filesDir, "playlists").apply { mkdirs() }
    private fun fileFor(ctx: Context, name: String) = File(dir(ctx), URLEncoder.encode(name, "UTF-8") + ".json")

    fun names(ctx: Context): List<String> =
        dir(ctx).listFiles { f -> f.name.endsWith(".json") }
            ?.map { URLDecoder.decode(it.name.removeSuffix(".json"), "UTF-8") }
            ?.sortedBy { it.lowercase() } ?: emptyList()

    fun save(ctx: Context, name: String, tracks: List<Track>) {
        runCatching { writeAtomic(fileFor(ctx, name), Track.listToJson(tracks)) }
    }

    fun load(ctx: Context, name: String): List<Track> =
        runCatching { Track.listFromJson(fileFor(ctx, name).readText()) }.getOrDefault(emptyList())

    fun delete(ctx: Context, name: String) {
        fileFor(ctx, name).delete()
    }
}
