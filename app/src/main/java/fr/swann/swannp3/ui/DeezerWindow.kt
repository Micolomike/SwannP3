package fr.swann.swannp3.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.swann.swannp3.external.ExternalHub
import fr.swann.swannp3.external.OutputCapture
import kotlinx.coroutines.delay

/** Fenêtre du mode Deezer : pochette, titre, état des autorisations et de la capture du son. */
@Composable
fun DeezerWindow(
    settings: UiSettings,
    onNotifAccess: () -> Unit,
    onAppSettings: () -> Unit,
    onMic: () -> Unit,
    onOpenDeezer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val info by ExternalHub.info.collectAsState()
    val notif by ExternalHub.notifAccess.collectAsState()
    val mic by ExternalHub.micGranted.collectAsState()
    val bt by ExternalHub.bluetooth.collectAsState()
    val cap by OutputCapture.status.collectAsState()
    // Rafraîchit l'indicateur « silence » chaque seconde
    val sec = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(1000); sec.longValue++ } }

    RetroWindow("DEEZER", modifier) {
        Column(
            Modifier.weight(1f).fillMaxWidth().lcd().padding(6.dp).verticalScroll(rememberScrollState()),
        ) {
            // Pochette + titres
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.width(120.dp).aspectRatio(1f).bevel(RC.Body, raised = false),
                    contentAlignment = Alignment.Center,
                ) {
                    val art = info?.art
                    if (art != null) {
                        Image(
                            bitmap = remember(art) { art.asImageBitmap() },
                            contentDescription = "Pochette",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().fillMaxHeight().padding(2.dp),
                        )
                    } else {
                        RetroText("pas de\npochette", color = RC.LcdDim, size = 10.sp, maxLines = 2)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    val i = info
                    if (i == null) {
                        RetroText(
                            if (notif) "Aucune lecture détectée.\nLance un morceau dans Deezer." else "Autorisation requise ↓",
                            color = RC.LcdText, size = 12.sp, maxLines = 3,
                        )
                    } else {
                        RetroText(i.title.ifBlank { "Sans titre" }, color = RC.PlCur, size = 14.sp, bold = true, maxLines = 3)
                        Spacer(Modifier.height(4.dp))
                        RetroText(i.artist, color = RC.LcdText, size = 12.sp, maxLines = 2)
                        RetroText(i.album, color = RC.LcdDim, size = 11.sp, maxLines = 2)
                        Spacer(Modifier.height(4.dp))
                        RetroText("via " + ExternalHub.appName(i.pkg), color = RC.Gold, size = 10.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            // 1. Télécommande
            StatusLine(
                "Télécommande",
                if (notif) "OK" else "accès aux notifications à autoriser",
                notif,
            )
            if (!notif) {
                RetroText(
                    "Si Android affiche « Paramètre restreint » : bouton INFOS APPLI, menu ⋮ en haut à droite, " +
                        "« Autoriser les paramètres restreints », puis recommence.",
                    color = RC.LcdDim, size = 10.sp, maxLines = 5,
                )
                Spacer(Modifier.height(4.dp))
                Row {
                    TextButton("AUTORISER", onNotifAccess)
                    Spacer(Modifier.width(4.dp))
                    TextButton("INFOS APPLI", onAppSettings)
                }
            }
            Spacer(Modifier.height(8.dp))

            // 2. Barres en direct
            sec.longValue
            val silent = OutputCapture.silentSince != 0L &&
                System.nanoTime() - OutputCapture.silentSince > 3_000_000_000L && info?.playing == true
            val (capText, capOk) = when {
                !mic -> "autorisation micro à donner" to false
                cap == OutputCapture.Status.BLOCKED -> "bloquée par le téléphone" to false
                silent -> "le téléphone ne renvoie que du silence" to false
                cap == OutputCapture.Status.OK -> "OK, les barres suivent la sortie son" to true
                else -> "en attente" to false
            }
            StatusLine("Barres en direct", capText, capOk)
            if (!mic) {
                RetroText(
                    "Android range la capture du son dans l'autorisation « micro ». SwannP3 n'enregistre rien : " +
                        "il lit seulement le niveau de ce qui sort du téléphone pour animer les barres.",
                    color = RC.LcdDim, size = 10.sp, maxLines = 5,
                )
                Spacer(Modifier.height(4.dp))
                TextButton("AUTORISER", onMic)
            }
            Spacer(Modifier.height(8.dp))

            // 3. Synchro selon la sortie
            val delayMs = if (bt) settings.extDelayBtMs else settings.extDelaySpeakerMs
            RetroText(
                "Sortie : " + (if (bt) "Bluetooth" else "haut-parleur / filaire") + " · retard des barres : $delayMs ms",
                color = RC.Gold, size = 11.sp, maxLines = 2,
            )
            RetroText(
                "Si les barres sont en avance sur le son, pousse vers la droite. Le réglage est mémorisé séparément pour le Bluetooth et le haut-parleur.",
                color = RC.LcdDim, size = 10.sp, maxLines = 4,
            )
            Spacer(Modifier.height(4.dp))
            RetroHSlider(
                value = { (if (bt) settings.extDelayBtMs else settings.extDelaySpeakerMs) / 800f },
                onChange = { v ->
                    val ms = (v * 800).toInt() / 10 * 10
                    if (bt) settings.extDelayBtMs = ms else settings.extDelaySpeakerMs = ms
                },
                modifier = Modifier.fillMaxWidth().height(18.dp),
            )
            Spacer(Modifier.height(10.dp))
            RetroText(
                "L'égaliseur de SwannP3 ne s'applique pas au son de Deezer. Pour régler le son de Deezer : " +
                    "Paramètres du téléphone → Sons et vibrations → Qualité et effets audio.",
                color = RC.LcdDim, size = 10.sp, maxLines = 5,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton("OUVRIR DEEZER", onOpenDeezer)
            Spacer(Modifier.weight(1f))
            TextButton("RETOUR À SWANNP3", { settings.extMode = false })
        }
    }
}

@Composable
private fun StatusLine(label: String, text: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(8.dp).height(10.dp)
                .bevel(if (ok) RC.LedOn else androidx.compose.ui.graphics.Color(0xFFB02010), raised = false, width = 1.dp)
        )
        Spacer(Modifier.width(6.dp))
        RetroText("$label : $text", color = if (ok) RC.LcdText else RC.Gold, size = 12.sp, maxLines = 2)
    }
}
