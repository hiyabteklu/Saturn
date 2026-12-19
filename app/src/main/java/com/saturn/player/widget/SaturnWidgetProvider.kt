package com.saturn.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.saturn.player.MainActivity
import com.saturn.player.R
import com.saturn.player.service.PlaybackService

/** 4x2 home screen RemoteViews widget (solid navy + silver hairline border per DESIGN.md §9). */
class SaturnWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_PLAY_PAUSE = "com.saturn.player.WIDGET_PLAY_PAUSE"
        const val ACTION_NEXT = "com.saturn.player.WIDGET_NEXT"
        const val ACTION_PREV = "com.saturn.player.WIDGET_PREV"
        private const val ACTION_WIDGET_RELAY = "com.saturn.player.WIDGET_ACTION"
        private const val EXTRA_CMD = "cmd"

        fun updateAll(context: Context, title: String, artist: String, isPlaying: Boolean) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SaturnWidgetProvider::class.java))
            if (ids.isEmpty()) return
            for (id in ids) {
                mgr.updateAppWidget(id, buildViews(context, title, artist, isPlaying))
            }
        }

        private fun buildViews(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean
        ): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_saturn)
            rv.setTextViewText(R.id.widget_title, title)
            rv.setTextViewText(R.id.widget_artist, artist)
            rv.setImageViewResource(
                R.id.widget_play_pause,
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            )

            val launchIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.widget_root, launchIntent)
            rv.setOnClickPendingIntent(R.id.widget_prev, cmdIntent(context, 1, ACTION_PREV))
            rv.setOnClickPendingIntent(R.id.widget_play_pause, cmdIntent(context, 2, ACTION_PLAY_PAUSE))
            rv.setOnClickPendingIntent(R.id.widget_next, cmdIntent(context, 3, ACTION_NEXT))
            return rv
        }

        private fun cmdIntent(context: Context, reqCode: Int, cmd: String): PendingIntent {
            val i = Intent(context, SaturnWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_RELAY
                putExtra(EXTRA_CMD, cmd)
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                i,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val rv = buildViews(context, "Saturn", "Tap to play", false)
        appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, rv) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_RELAY) {
            val cmd = intent.getStringExtra(EXTRA_CMD) ?: return
            val svcIntent = Intent(context, PlaybackService::class.java).apply { action = cmd }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.startForegroundService(svcIntent) }
                    .onFailure { context.startService(svcIntent) }
            } else {
                context.startService(svcIntent)
            }
        }
    }
}
