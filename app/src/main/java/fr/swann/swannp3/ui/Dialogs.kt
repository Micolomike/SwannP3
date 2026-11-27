package fr.swann.swannp3.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

data class MenuItem(val label: String, val action: () -> Unit)

@Composable
fun RetroDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        RetroWindow(title, Modifier.widthIn(max = 380.dp), onClose = onDismiss) {
            content()
        }
    }
}

@Composable
fun MenuDialog(title: String, items: List<MenuItem>, onDismiss: () -> Unit, header: String? = null) {
    RetroDialog(title, onDismiss) {
        if (header != null) {
            RetroText(header, Modifier.padding(4.dp), color = RC.Gold, size = 11.sp, maxLines = 4)
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp).lcd()) {
            items(items) { m ->
                RetroText(
                    m.label,
                    Modifier
                        .fillMaxWidth()
                        .clickable { m.action() }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    color = RC.LcdText, size = 14.sp,
                )
            }
        }
    }
}

@Composable
fun TextInputDialog(title: String, initial: String, onOk: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    RetroDialog(title, onDismiss) {
        BasicTextField(
            value = text,
            onValueChange = { text = it.take(60) },
            singleLine = true,
            textStyle = TextStyle(color = RC.LcdText, fontSize = 15.sp, fontFamily = RC.Mono),
            cursorBrush = SolidColor(RC.LcdText),
            modifier = Modifier.fillMaxWidth().lcd().padding(8.dp).focusRequester(focus),
        )
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            TextButton("ANNULER", onDismiss)
            Spacer(Modifier.width(6.dp))
            TextButton("  OK  ", { if (text.isNotBlank()) onOk(text.trim()) })
        }
    }
}

@Composable
fun SettingsDialog(settings: UiSettings, onDismiss: () -> Unit) {
    RetroDialog("RÉGLAGES", onDismiss) {
        Column(Modifier.fillMaxWidth().lcd().padding(8.dp)) {
            RetroText("Analyseur (touche l'écran pour changer)", color = RC.Gold, size = 11.sp, maxLines = 2)
            Spacer(Modifier.height(4.dp))
            Row {
                LedToggle("BARRES", settings.analyzerMode == 0, { settings.analyzerMode = 0 })
                Spacer(Modifier.width(4.dp))
                LedToggle("OSCILLO", settings.analyzerMode == 1, { settings.analyzerMode = 1 })
                Spacer(Modifier.width(4.dp))
                LedToggle("ÉTEINT", settings.analyzerMode == 2, { settings.analyzerMode = 2 })
            }
            Spacer(Modifier.height(8.dp))
            LedToggle("Crêtes suspendues", settings.peaks, { settings.peaks = !settings.peaks })
            Spacer(Modifier.height(10.dp))
            LedToggle("Synchro automatique image / son", settings.syncAuto, { settings.syncAuto = !settings.syncAuto })
            Spacer(Modifier.height(4.dp))
            if (settings.syncAuto) {
                RetroText(
                    "Correction fine : " + (if (settings.syncFineMs > 0) "+" else "") + "${settings.syncFineMs} ms",
                    color = RC.Gold, size = 11.sp,
                )
                RetroText(
                    "Le retard Bluetooth est compensé tout seul. Si les barres restent en avance, pousse vers la droite.",
                    color = RC.LcdDim, size = 10.sp, maxLines = 3,
                )
                Spacer(Modifier.height(4.dp))
                RetroHSlider(
                    value = { (settings.syncFineMs + 300) / 600f },
                    onChange = { v ->
                        val ms = ((v * 600).toInt() - 300) / 10 * 10
                        settings.syncFineMs = if (kotlin.math.abs(ms) <= 10) 0 else ms
                    },
                    modifier = Modifier.fillMaxWidth().height(18.dp),
                    centerMark = true,
                )
            } else {
                RetroText("Retard fixe : ${settings.syncMs} ms", color = RC.Gold, size = 11.sp)
                RetroText("Augmente si les barres sont en avance sur la musique.", color = RC.LcdDim, size = 10.sp, maxLines = 2)
                Spacer(Modifier.height(4.dp))
                RetroHSlider(
                    value = { settings.syncMs / 1000f },
                    onChange = { settings.syncMs = ((it * 1000).toInt() / 10) * 10 },
                    modifier = Modifier.fillMaxWidth().height(18.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            LedToggle("Temps restant (au lieu d'écoulé)", settings.timeRemaining, { settings.timeRemaining = !settings.timeRemaining })
            Spacer(Modifier.height(6.dp))
            LedToggle("Garder l'écran allumé", settings.keepScreenOn, { settings.keepScreenOn = !settings.keepScreenOn })
        }
    }
}

@Composable
fun AboutDialog(version: String, onDismiss: () -> Unit) {
    RetroDialog("À PROPOS", onDismiss) {
        Column(Modifier.fillMaxWidth().lcd().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            RetroText("SwannP3", color = RC.Gold, size = 18.sp, bold = true)
            RetroText("version $version", color = RC.LcdText, size = 11.sp)
            Spacer(Modifier.height(8.dp))
            RetroText(
                "Lecteur audio rétro pour Galaxy S25,\n" +
                    "dans l'esprit des lecteurs MP3\nWindows de la fin des années 90.\n\n" +
                    "Touches utiles :\n" +
                    "• toucher le temps : écoulé / restant\n" +
                    "• toucher l'analyseur : barres / oscillo / éteint\n" +
                    "• appui long sur un morceau : sélection\n" +
                    "• ⏏ : ajouter de la musique",
                color = RC.LcdText, size = 11.sp, maxLines = 14,
            )
        }
    }
}

@Composable
fun LoadingDialog(text: String) {
    Dialog(onDismissRequest = {}) {
        RetroWindow("PATIENCE") {
            RetroText(text, Modifier.fillMaxWidth().lcd().padding(12.dp), color = RC.LcdText, size = 13.sp)
        }
    }
}
