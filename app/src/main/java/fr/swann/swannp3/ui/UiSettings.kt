package fr.swann.swannp3.ui

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/** Réglages d'affichage, mémorisés. */
class UiSettings(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("ui", Context.MODE_PRIVATE)

    private val _analyzer = mutableIntStateOf(p.getInt("analyzer", 0))
    /** 0 = barres, 1 = oscilloscope, 2 = éteint */
    var analyzerMode: Int
        get() = _analyzer.intValue
        set(v) { _analyzer.intValue = v; p.edit().putInt("analyzer", v).apply() }

    private val _peaks = mutableStateOf(p.getBoolean("peaks", true))
    var peaks: Boolean
        get() = _peaks.value
        set(v) { _peaks.value = v; p.edit().putBoolean("peaks", v).apply() }

    private val _sync = mutableIntStateOf(p.getInt("sync", 300))
    var syncMs: Int
        get() = _sync.intValue
        set(v) { _sync.intValue = v; p.edit().putInt("sync", v).apply() }

    private val _syncAuto = mutableStateOf(p.getBoolean("sync_auto", true))
    var syncAuto: Boolean
        get() = _syncAuto.value
        set(v) { _syncAuto.value = v; p.edit().putBoolean("sync_auto", v).apply() }

    private val _syncFine = mutableIntStateOf(p.getInt("sync_fine", 0))
    /** Correction fine en mode automatique, -300 .. +300 ms (positif = barres retardées). */
    var syncFineMs: Int
        get() = _syncFine.intValue
        set(v) { _syncFine.intValue = v; p.edit().putInt("sync_fine", v).apply() }

    private val _remaining = mutableStateOf(p.getBoolean("remaining", false))
    var timeRemaining: Boolean
        get() = _remaining.value
        set(v) { _remaining.value = v; p.edit().putBoolean("remaining", v).apply() }

    private val _showEq = mutableStateOf(p.getBoolean("show_eq", true))
    var showEq: Boolean
        get() = _showEq.value
        set(v) { _showEq.value = v; p.edit().putBoolean("show_eq", v).apply() }

    private val _showPl = mutableStateOf(p.getBoolean("show_pl", true))
    var showPl: Boolean
        get() = _showPl.value
        set(v) { _showPl.value = v; p.edit().putBoolean("show_pl", v).apply() }

    private val _keepOn = mutableStateOf(p.getBoolean("keep_on", false))
    var keepScreenOn: Boolean
        get() = _keepOn.value
        set(v) { _keepOn.value = v; p.edit().putBoolean("keep_on", v).apply() }

    var firstRun: Boolean
        get() = p.getBoolean("first_run", true)
        set(v) { p.edit().putBoolean("first_run", v).apply() }
}
