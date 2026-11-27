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
 * L'interface lit la fenêtre correspondant à ce qui sort réellement du haut-parleur,
 * en retranchant la latence du tampon audio (réglable dans les réglages).
 */
class AnalyzerTap {
    private val size = 1 shl 16
    private val mask = size - 1
    private val ring = FloatArray(size)
    @Volatile private var written = 0L
    @Volatile private var lastWriteNanos = 0L

    fun write(src: FloatArray, n: Int) {
        var w = written
        for (i in 0 until n) {
            ring[(w and mask.toLong()).toInt()] = src[i]
            w++
        }
        written = w
        lastWriteNanos = System.nanoTime()
    }

    fun reset() {
        written = 0L
        lastWriteNanos = 0L
    }

    /** Copie dans [out] les échantillons « en cours d'écoute ». Renvoie false si rien d'exploitable. */
    fun read(out: FloatArray, latencyMs: Int, rate: Int): Boolean {
        val w = written
        val t = lastWriteNanos
        if (w < out.size || t == 0L) return false
        val latencyFrames = latencyMs.toLong() * rate / 1000
        val elapsedFrames = ((System.nanoTime() - t) / 1_000_000_000.0 * rate).toLong()
            .coerceIn(0L, latencyFrames)
        var end = w - latencyFrames + elapsedFrames
        if (end > w) end = w
        val start = end - out.size
        if (start < 0 || start < w - size + 1) return false
        for (i in out.indices) out[i] = ring[((start + i) and mask.toLong()).toInt()]
        return true
    }
}
