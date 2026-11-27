package fr.swann.swannp3.ui

import android.Manifest
import android.app.Activity
import android.provider.Settings
import fr.swann.swannp3.external.ExternalHub
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import fr.swann.swannp3.audio.AudioFx
import fr.swann.swannp3.data.Library
import fr.swann.swannp3.data.PlaylistStore
import fr.swann.swannp3.data.Track
import fr.swann.swannp3.playback.SleepTimer
import kotlinx.coroutines.launch

private sealed class Dlg {
    data object Main : Dlg()
    data object Add : Dlg()
    data object Remove : Dlg()
    data object Select : Dlg()
    data object Sort : Dlg()
    data object Lists : Dlg()
    data object SaveList : Dlg()
    data object LoadList : Dlg()
    data object DeleteList : Dlg()
    data class Groups(val title: String, val groups: List<Pair<String, List<Track>>>) : Dlg()
    data object Presets : Dlg()
    data object SavePreset : Dlg()
    data object DeletePreset : Dlg()
    data object Sleep : Dlg()
    data object Settings : Dlg()
    data object About : Dlg()
    data class Loading(val text: String) : Dlg()
}

@Composable
fun SwannP3App(hub: PlayerHub, settings: UiSettings, version: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val tick = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { tick.longValue = it }
    }

    var dialog by remember { mutableStateOf<Dlg?>(null) }
    var selection by remember { mutableStateOf(setOf<Int>()) }
    val items by hub.items.collectAsState()
    LaunchedEffect(items) { selection = emptySet() }

    // Écran allumé
    val keepOn = settings.keepScreenOn
    DisposableEffect(keepOn) {
        val w = (ctx as? Activity)?.window
        if (keepOn) w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { }
    }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    // Action en attente de la permission d'accès à la musique
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val next = afterPermission
        afterPermission = null
        if (ok) next?.invoke() else toast("Sans cette autorisation, utilise « Des fichiers… »")
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        ExternalHub.refresh()
        if (!ok) toast("Autorisation refusée : les barres resteront à plat en mode Deezer")
    }

    fun openDeezer() {
        if (!ExternalHub.launchDeezer(ctx)) toast("Deezer n'est pas installé")
    }

    fun withLibrary(block: (List<Track>) -> Unit) {
        val run = {
            dialog = Dlg.Loading("Lecture de la bibliothèque…")
            scope.launch {
                val lib = Library.loadAll(ctx)
                dialog = null
                if (lib.isEmpty()) toast("Aucun morceau trouvé sur le téléphone") else block(lib)
            }
            Unit
        }
        if (Library.hasPermission(ctx)) run() else {
            afterPermission = run
            permLauncher.launch(Library.audioPermission)
        }
    }

    // Premier lancement : on charge toute la musique du téléphone
    LaunchedEffect(Unit) {
        if (settings.firstRun) {
            settings.firstRun = false
            if (hub.items.value.isEmpty()) withLibrary { hub.replaceAll(it) }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        dialog = Dlg.Loading("Lecture des fichiers…")
        scope.launch {
            val tracks = uris.mapNotNull { u ->
                runCatching {
                    ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                Library.fromDocument(ctx, u)
            }
            dialog = null
            hub.addTracks(tracks)
            toast("${tracks.size} morceau(x) ajouté(s)")
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(RC.Screen)
            .systemBarsPadding()
            .padding(4.dp)
    ) {
        MainWindow(
            hub, settings, tick,
            onMenu = { dialog = Dlg.Main },
            onEject = { if (settings.extMode) openDeezer() else dialog = Dlg.Add },
        )
        if (settings.extMode) {
            Spacer(Modifier.height(4.dp))
            DeezerWindow(
                settings = settings,
                onNotifAccess = {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                },
                onAppSettings = {
                    runCatching {
                        ctx.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                        )
                    }
                },
                onMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onOpenDeezer = { openDeezer() },
                modifier = Modifier.weight(1f),
            )
        } else if (settings.showEq) {
            Spacer(Modifier.height(4.dp))
            EqWindow(onPresets = { dialog = Dlg.Presets })
        }
        if (settings.extMode) Unit else if (settings.showPl) {
            Spacer(Modifier.height(4.dp))
            PlaylistWindow(
                hub = hub,
                selection = selection,
                onSelectionChange = { selection = it },
                onAdd = { dialog = Dlg.Add },
                onRemove = { dialog = Dlg.Remove },
                onSelect = { dialog = Dlg.Select },
                onSort = { dialog = Dlg.Sort },
                onList = { dialog = Dlg.Lists },
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
    }

    // Mode Deezer : démarre / arrête la télécommande et la capture
    val ext = settings.extMode
    LaunchedEffect(ext) {
        if (ext) hub.pauseIfPlaying()
        ExternalHub.setWanted(ctx, ext)
    }

    val close = { dialog = null }
    fun item(label: String, action: () -> Unit) = MenuItem(label) { dialog = null; action() }

    fun groupDialog(title: String, lib: List<Track>, key: (Track) -> String) {
        val groups = lib.groupBy(key).toList().sortedBy { it.first.lowercase() }
        dialog = Dlg.Groups(title, groups)
    }

    when (val d = dialog) {
        null -> Unit
        Dlg.Main -> MenuDialog(
            "MENU",
            listOf(
                item(if (settings.extMode) "Revenir à la musique de SwannP3" else "Mode Deezer (télécommande + barres en direct)") {
                    settings.extMode = !settings.extMode
                },
                item("Ajouter de la musique…") { settings.extMode = false; dialog = Dlg.Add },
                item("Préréglages d'égaliseur…") { dialog = Dlg.Presets },
                item("Minuteur de sommeil…") { dialog = Dlg.Sleep },
                item("Réglages…") { dialog = Dlg.Settings },
                item("À propos") { dialog = Dlg.About },
                item("Quitter") {
                    hub.stop()
                    (ctx as? Activity)?.finishAndRemoveTask()
                },
            ),
            close,
        )

        Dlg.Add -> MenuDialog(
            "AJOUTER",
            listOf(
                item("Toute la musique (remplace la playlist)") { withLibrary { hub.replaceAll(it) } },
                item("Toute la musique (à la suite)") { withLibrary { hub.addTracks(it) } },
                item("Un dossier…") { withLibrary { lib -> groupDialog("DOSSIERS", lib) { it.folder.ifBlank { "(racine)" } } } },
                item("Un album…") { withLibrary { lib -> groupDialog("ALBUMS", lib) { t -> (t.album.ifBlank { "(sans album)" }) + if (t.artist.isNotBlank()) " - " + t.artist else "" } } },
                item("Un artiste…") { withLibrary { lib -> groupDialog("ARTISTES", lib) { it.artist.ifBlank { "(artiste inconnu)" } } } },
                item("Des fichiers…") { filePicker.launch(arrayOf("audio/*")) },
            ),
            close,
        )

        is Dlg.Groups -> {
            MenuDialog(
                d.title,
                d.groups.map { (name, tracks) ->
                    MenuItem("$name (${tracks.size})") {
                        dialog = null
                        val sorted = tracks.sortedWith(compareBy<Track>({ it.trackNo }, { it.fileName.lowercase() }))
                        hub.addTracks(sorted, play = hub.items.value.isEmpty())
                        toast("${tracks.size} morceau(x) ajouté(s)")
                    }
                },
                close,
                header = "Touche un élément pour l'ajouter à la playlist.",
            )
        }

        Dlg.Remove -> MenuDialog(
            "SUPPRIMER",
            listOf(
                item("Supprimer la sélection (${selection.size})") { hub.removeIndices(selection) },
                item("Garder uniquement la sélection") { if (selection.isNotEmpty()) hub.keepIndices(selection) },
                item("Supprimer les doublons") { hub.removeDuplicates() },
                item("Tout effacer") { hub.clear() },
            ),
            close,
            header = if (selection.isEmpty()) "Astuce : appui long sur un morceau pour le sélectionner." else null,
        )

        Dlg.Select -> MenuDialog(
            "SÉLECTION",
            listOf(
                item("Tout sélectionner") { selection = items.indices.toSet() },
                item("Ne rien sélectionner") { selection = emptySet() },
                item("Inverser la sélection") { selection = items.indices.filter { it !in selection }.toSet() },
            ),
            close,
        )

        Dlg.Sort -> {
            fun sortBy(sel: (Track) -> String) {
                val order = items.indices.sortedWith(compareBy<Int> { sel(items[it]).lowercase() })
                hub.reorder(order)
            }
            MenuDialog(
                "TRIER",
                listOf(
                    item("Par titre") { sortBy { it.title } },
                    item("Par artiste") { sortBy { it.artist + "\u0000" + it.album + "\u0000" + "%04d".format(it.trackNo) } },
                    item("Par album") { sortBy { it.album + "\u0000" + "%04d".format(it.trackNo) } },
                    item("Par dossier / nom de fichier") { sortBy { it.folder + "/" + it.fileName } },
                    item("Inverser l'ordre") { hub.reorder(items.indices.toList().reversed()) },
                    item("Mélanger") { hub.reorder(items.indices.shuffled()) },
                ),
                close,
            )
        }

        Dlg.Lists -> MenuDialog(
            "PLAYLISTS",
            listOf(
                item("Enregistrer la playlist…") { dialog = Dlg.SaveList },
                item("Charger une playlist…") { dialog = Dlg.LoadList },
                item("Supprimer une playlist…") { dialog = Dlg.DeleteList },
            ),
            close,
        )

        Dlg.SaveList -> TextInputDialog("ENREGISTRER", "Ma playlist", { name ->
            PlaylistStore.save(ctx, name, items)
            dialog = null
            toast("Playlist « $name » enregistrée")
        }, close)

        Dlg.LoadList -> {
            val names = remember { PlaylistStore.names(ctx) }
            MenuDialog(
                "CHARGER",
                names.map { n -> item(n) { hub.replaceAll(PlaylistStore.load(ctx, n)) } },
                close,
                header = if (names.isEmpty()) "Aucune playlist enregistrée." else null,
            )
        }

        Dlg.DeleteList -> {
            val names = remember { PlaylistStore.names(ctx) }
            MenuDialog(
                "SUPPRIMER UNE PLAYLIST",
                names.map { n -> item(n) { PlaylistStore.delete(ctx, n); toast("« $n » supprimée") } },
                close,
                header = if (names.isEmpty()) "Aucune playlist enregistrée." else null,
            )
        }

        Dlg.Presets -> {
            val custom = remember { AudioFx.customPresets() }
            MenuDialog(
                "PRÉRÉGLAGES",
                AudioFx.builtInPresets.map { (n, g) -> item(n) { AudioFx.setGains(g) } } +
                    custom.map { (n, g) -> item("★ $n") { AudioFx.setGains(g) } } +
                    listOf(
                        item("Enregistrer le réglage actuel…") { dialog = Dlg.SavePreset },
                        item("Supprimer un préréglage perso…") { dialog = Dlg.DeletePreset },
                    ),
                close,
            )
        }

        Dlg.SavePreset -> TextInputDialog("NOM DU PRÉRÉGLAGE", "Perso", { name ->
            AudioFx.saveCustomPreset(name)
            dialog = null
            toast("Préréglage « $name » enregistré")
        }, close)

        Dlg.DeletePreset -> {
            val custom = remember { AudioFx.customPresets() }
            MenuDialog(
                "SUPPRIMER",
                custom.map { (n, _) -> item(n) { AudioFx.deleteCustomPreset(n) } },
                close,
                header = if (custom.isEmpty()) "Aucun préréglage perso." else null,
            )
        }

        Dlg.Sleep -> {
            val st by SleepTimer.state.collectAsState()
            MenuDialog(
                "MINUTEUR DE SOMMEIL",
                listOf(15, 30, 45, 60, 90, 120).map { m ->
                    item(if (m < 60) "$m minutes" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60}") { SleepTimer.startMinutes(m) }
                } + listOf(
                    item("À la fin du morceau") { SleepTimer.endOfTrack() },
                    item("Désactiver") { SleepTimer.cancel() },
                ),
                close,
                header = (if (st is SleepTimer.State.Off) "Minuteur inactif." else "Minuteur actif.") +
                    " Le son baisse doucement pendant les 20 dernières secondes.",
            )
        }

        Dlg.Settings -> SettingsDialog(settings, close)
        Dlg.About -> AboutDialog(version, close)
        is Dlg.Loading -> LoadingDialog(d.text)
    }
}
