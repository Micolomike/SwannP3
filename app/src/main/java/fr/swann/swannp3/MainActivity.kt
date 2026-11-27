package fr.swann.swannp3

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import fr.swann.swannp3.audio.AudioFx
import fr.swann.swannp3.ui.PlayerHub
import fr.swann.swannp3.ui.SwannP3App
import fr.swann.swannp3.ui.UiSettings

class MainActivity : ComponentActivity() {

    private lateinit var hub: PlayerHub

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AudioFx.init(this)
        hub = PlayerHub(applicationContext)
        val settings = UiSettings(this)
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "?"
        setContent { SwannP3App(hub, settings, version) }
    }

    override fun onStart() {
        super.onStart()
        hub.connect()
    }

    override fun onStop() {
        hub.release()
        super.onStop()
    }
}
