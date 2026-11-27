package fr.swann.swannp3.audio

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class EqState(
    val enabled: Boolean = false,
    val preampDb: Float = 0f,
    val gains: List<Float> = List(AudioFx.BANDS) { 0f },
)

/**
 * État partagé entre l'interface et le moteur audio (même processus).
 * Les champs @Volatile sont lus par le thread audio dans [EqAnalyzerProcessor].
 */
object AudioFx {
    const val BANDS = 10
    const val MAX_DB = 12f
    val FREQS = floatArrayOf(60f, 170f, 310f, 600f, 1000f, 3000f, 6000f, 12000f, 14000f, 16000f)
    val LABELS = arrayOf("60", "170", "310", "600", "1K", "3K", "6K", "12K", "14K", "16K")

    // Lus par le thread audio
    @Volatile var eqEnabled = false
    @Volatile var preampDb = 0f
    @Volatile var gainsDb = FloatArray(BANDS)
    @Volatile var version = 0
    @Volatile var balance = 0f          // -1 (gauche) .. +1 (droite)
    @Volatile var fadeGain = 1f         // fondu du minuteur de sommeil
    @Volatile var sampleRate = 44100
    @Volatile var channels = 2

    // Synchronisation automatique (renseignée par SyncAudioSink sur le thread de lecture)
    /** Horodatage (µs, base du lecteur) du tampon en cours d'entrée dans le moteur audio. */
    @Volatile var inputPtsUs = Long.MIN_VALUE
    /** Position réellement entendue, latence Bluetooth comprise, telle que calculée par ExoPlayer. */
    @Volatile var playoutUs = Long.MIN_VALUE
    @Volatile var playoutNanos = 0L

    val analyzer = AnalyzerTap()

    private val _eq = MutableStateFlow(EqState())
    val eq: StateFlow<EqState> = _eq
    private val _balance = MutableStateFlow(0f)
    val balanceFlow: StateFlow<Float> = _balance

    private var prefs: SharedPreferences? = null

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("fx", Context.MODE_PRIVATE)
        prefs = p
        val gains = runCatching {
            val arr = JSONArray(p.getString("gains", "[]"))
            List(BANDS) { i -> if (i < arr.length()) arr.getDouble(i).toFloat() else 0f }
        }.getOrDefault(List(BANDS) { 0f })
        val s = EqState(p.getBoolean("enabled", false), p.getFloat("preamp", 0f), gains)
        applyEq(s, save = false)
        setBalance(p.getFloat("balance", 0f), save = false)
    }

    fun applyEq(s: EqState, save: Boolean = true) {
        val clamped = s.copy(
            preampDb = s.preampDb.coerceIn(-MAX_DB, MAX_DB),
            gains = s.gains.map { it.coerceIn(-MAX_DB, MAX_DB) },
        )
        _eq.value = clamped
        gainsDb = clamped.gains.toFloatArray()
        preampDb = clamped.preampDb
        eqEnabled = clamped.enabled
        version++
        if (save) prefs?.edit()
            ?.putBoolean("enabled", clamped.enabled)
            ?.putFloat("preamp", clamped.preampDb)
            ?.putString("gains", JSONArray(clamped.gains.map { it.toDouble() }).toString())
            ?.apply()
    }

    fun setEnabled(on: Boolean) = applyEq(_eq.value.copy(enabled = on))
    fun setPreamp(db: Float) = applyEq(_eq.value.copy(preampDb = db))
    fun setBand(i: Int, db: Float) =
        applyEq(_eq.value.copy(gains = _eq.value.gains.toMutableList().also { it[i] = db }))

    fun setGains(g: FloatArray) = applyEq(_eq.value.copy(gains = g.toList(), enabled = true))

    fun setBalance(v: Float, save: Boolean = true) {
        val b = v.coerceIn(-1f, 1f)
        balance = b
        _balance.value = b
        if (save) prefs?.edit()?.putFloat("balance", b)?.apply()
    }

    // ---------- Préréglages ----------
    val builtInPresets: List<Pair<String, FloatArray>> = listOf(
        "Plat" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Rock" to floatArrayOf(5f, 4f, 3f, -1f, -2f, -1f, 2f, 4f, 5f, 5f),
        "Pop" to floatArrayOf(-1f, 2f, 4f, 5f, 3f, 0f, -1f, -1f, -1f, -1f),
        "Jazz" to floatArrayOf(3f, 2f, 1f, 2f, -1f, -1f, 0f, 1f, 2f, 3f),
        "Classique" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, -3f, -4f, -4f, -6f),
        "Dance" to floatArrayOf(7f, 5f, 2f, 0f, 0f, -2f, -3f, -3f, 0f, 0f),
        "Électro" to floatArrayOf(5f, 4f, 1f, 0f, -2f, 2f, 1f, 2f, 4f, 5f),
        "Hip-hop" to floatArrayOf(6f, 5f, 2f, 3f, -1f, -1f, 1f, 0f, 2f, 3f),
        "Basses +" to floatArrayOf(8f, 6f, 4f, 1f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Aigus +" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 2f, 4f, 6f, 7f, 8f),
        "Voix" to floatArrayOf(-2f, -1f, 0f, 3f, 5f, 4f, 2f, 0f, -1f, -2f),
        "Casque" to floatArrayOf(4f, 2f, 0f, -1f, 0f, 1f, 3f, 4f, 4f, 3f),
        "Grande salle" to floatArrayOf(6f, 5f, 3f, 0f, 0f, 0f, 3f, 4f, 4f, 4f),
        "Voiture" to floatArrayOf(5f, 4f, 2f, 0f, -1f, 0f, 2f, 3f, 3f, 2f),
    )

    fun customPresets(): List<Pair<String, FloatArray>> {
        val raw = prefs?.getString("custom_presets", "{}") ?: "{}"
        return runCatching {
            val o = JSONObject(raw)
            o.keys().asSequence().map { k ->
                val a = o.getJSONArray(k)
                k to FloatArray(BANDS) { i -> if (i < a.length()) a.getDouble(i).toFloat() else 0f }
            }.sortedBy { it.first.lowercase() }.toList()
        }.getOrDefault(emptyList())
    }

    fun saveCustomPreset(name: String) {
        val p = prefs ?: return
        val o = runCatching { JSONObject(p.getString("custom_presets", "{}")) }.getOrDefault(JSONObject())
        o.put(name, JSONArray(_eq.value.gains.map { it.toDouble() }))
        p.edit().putString("custom_presets", o.toString()).apply()
    }

    fun deleteCustomPreset(name: String) {
        val p = prefs ?: return
        val o = runCatching { JSONObject(p.getString("custom_presets", "{}")) }.getOrDefault(JSONObject())
        o.remove(name)
        p.edit().putString("custom_presets", o.toString()).apply()
    }
}

/**
 * Tampon circulaire alimenté par le thread audio (signal mono, après égaliseur).
 * Chaque bloc écrit est horodaté avec le temps média du lecteur, ce qui permet
 * de retrouver exactement les échantillons qui sortent du haut-parleur ou de
 * l'enceinte Bluetooth (ExoPlayer connaît la latence de sortie).
 */
class AnalyzerTap {
    private val size = 1 shl 17
    private val mask = (size - 1).toLong()
    private val ring = FloatArray(size)
    @Volatile private var written = 0L
    @Volatile private var lastWriteNanos = 0L

    private val markN = 512
    private val markFrame = LongArray(markN)
    private val markPts = LongArray(markN)
    @Volatile private var markCount = 0L

    fun write(src: FloatArray, n: Int, ptsUs: Long) {
        var w = written
        if (ptsUs != Long.MIN_VALUE) {
            val m = (markCount % markN).toInt()
            markFrame[m] = w
            markPts[m] = ptsUs
            markCount = markCount + 1
        }
        for (i in 0 until n) {
            ring[(w and mask).toInt()] = src[i]
            w++
        }
        written = w
        lastWriteNanos = System.nanoTime()
    }

    fun reset() {
        markCount = 0L
    }

    private fun copy(out: FloatArray, end: Long): Boolean {
        val w = written
        val e = minOf(end, w)
        val start = e - out.size
        if (start < 0 || start < w - size + 1) return false
        for (i in out.indices) out[i] = ring[((start + i) and mask).toInt()]
        return true
    }

    /**
     * Mode automatique : se cale sur la position de sortie d'ExoPlayer.
     * [fineMs] positif = images retardées. Renvoie false si l'horloge n'est pas disponible.
     */
    fun readSynced(out: FloatArray, rate: Int, fineMs: Int): Boolean {
        val pUs = AudioFx.playoutUs
        if (pUs == Long.MIN_VALUE) return false
        val elapsedUs = ((System.nanoTime() - AudioFx.playoutNanos) / 1000).coerceIn(0L, 250_000L)
        val target = pUs + elapsedUs - fineMs * 1000L
        val count = markCount
        val first = maxOf(0L, count - markN)
        var k = count - 1
        while (k >= first) {
            val m = (k % markN).toInt()
            val pts = markPts[m]
            if (pts <= target && target - pts < 3_000_000L) {
                val end = markFrame[m] + (target - pts) * rate / 1_000_000L
                return copy(out, end)
            }
            k--
        }
        return false
    }

    /** Mode manuel : latence fixe estimée par l'utilisateur. */
    fun read(out: FloatArray, latencyMs: Int, rate: Int): Boolean {
        val w = written
        val t = lastWriteNanos
        if (w < out.size || t == 0L) return false
        val latencyFrames = latencyMs.toLong() * rate / 1000
        val elapsedFrames = ((System.nanoTime() - t) / 1_000_000_000.0 * rate).toLong()
            .coerceIn(0L, latencyFrames)
        return copy(out, w - latencyFrames + elapsedFrames)
    }
}
