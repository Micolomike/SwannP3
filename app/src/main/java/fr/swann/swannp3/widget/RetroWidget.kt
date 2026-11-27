package fr.swann.swannp3.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import fr.swann.swannp3.MainActivity
import fr.swann.swannp3.R
import fr.swann.swannp3.data.Prefs
import fr.swann.swannp3.playback.PlaybackService

/** Mini lecteur rétro pour l'écran d'accueil. */
class RetroWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        val p = Prefs.state(context)
        mgr.updateAppWidget(ids, views(context, p.getString("w_title", "") ?: "", p.getBoolean("w_playing", false)))
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != null && action.startsWith(ACTION_PREFIX)) {
            val pending = goAsync()
            val app = context.applicationContext
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val future = MediaController.Builder(app, token).buildAsync()
            future.addListener({
                val c = runCatching { future.get() }.getOrNull()
                if (c == null) {
                    pending.finish()
                    return@addListener
                }
                runCatching {
                    when (action) {
                        ACTION_TOGGLE -> if (c.isPlaying) c.pause() else {
                            if (c.playbackState == Player.STATE_IDLE) c.prepare()
                            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
                            c.play()
                        }
                        ACTION_NEXT -> c.seekToNextMediaItem()
                        ACTION_PREV -> c.seekToPreviousMediaItem()
                        ACTION_STOP -> { c.pause(); c.seekTo(0) }
                    }
                }
                Handler(Looper.getMainLooper()).postDelayed({
                    c.release()
                    pending.finish()
                }, 1500)
            }, ContextCompat.getMainExecutor(app))
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        private const val ACTION_PREFIX = "fr.swann.swannp3.widget."
        private const val ACTION_TOGGLE = ACTION_PREFIX + "TOGGLE"
        private const val ACTION_NEXT = ACTION_PREFIX + "NEXT"
        private const val ACTION_PREV = ACTION_PREFIX + "PREV"
        private const val ACTION_STOP = ACTION_PREFIX + "STOP"

        private fun actionIntent(ctx: Context, action: String, req: Int): PendingIntent =
            PendingIntent.getBroadcast(
                ctx, req,
                Intent(ctx, RetroWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        private fun views(ctx: Context, title: String, playing: Boolean): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_retro)
            v.setTextViewText(R.id.w_title, title.ifBlank { ctx.getString(R.string.widget_empty) })
            v.setTextViewText(R.id.w_state, if (playing) "▶" else "❚❚")
            v.setImageViewResource(R.id.w_toggle, if (playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
            v.setOnClickPendingIntent(R.id.w_prev, actionIntent(ctx, ACTION_PREV, 1))
            v.setOnClickPendingIntent(R.id.w_toggle, actionIntent(ctx, ACTION_TOGGLE, 2))
            v.setOnClickPendingIntent(R.id.w_stop, actionIntent(ctx, ACTION_STOP, 3))
            v.setOnClickPendingIntent(R.id.w_next, actionIntent(ctx, ACTION_NEXT, 4))
            v.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(
                    ctx, 5, Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            return v
        }

        /** Mise à jour depuis le service. [title] null = garder le dernier titre. */
        fun push(ctx: Context, title: String?, playing: Boolean) {
            val p = Prefs.state(ctx)
            val t = title ?: (p.getString("w_title", "") ?: "")
            p.edit().putString("w_title", t).putBoolean("w_playing", playing).apply()
            val mgr = AppWidgetManager.getInstance(ctx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, RetroWidget::class.java))
            if (ids.isEmpty()) return
            mgr.updateAppWidget(ids, views(ctx, t, playing))
        }
    }
}
