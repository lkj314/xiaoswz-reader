package com.xiaoswz.reader.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.xiaoswz.reader.MainActivity
import com.xiaoswz.reader.R

/**
 * 听书前台保活服务（0.20.6）。
 *
 * 只做三件事：**保活进程 / 通知栏控制 / 把命令转发给阅读器**。
 * TTS 引擎仍由 ReaderScreen 持有（朗读进度、句级高亮都在那边），
 * 本服务不持有引擎，避免两套状态打架。
 *
 * 为什么必须有它：没有前台服务时，锁屏或切后台一段时间后进程会被回收，
 * TTS 随之中断；有了前台服务 + 活跃 MediaSession，朗读可以持续。
 */
class TtsPlaybackService : Service() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        session = MediaSession(this, "surf-reader-tts").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = dispatch(CMD_TOGGLE)
                override fun onPause() = dispatch(CMD_TOGGLE)
                override fun onSkipToNext() = dispatch(CMD_NEXT)
                override fun onSkipToPrevious() = dispatch(CMD_PREV)
                override fun onStop() = stopSelf()
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "听书" }
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
                startForeground(NOTIFICATION_ID, buildNotification(title, subtitle))
            }
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_TOGGLE -> dispatch(CMD_TOGGLE)
            ACTION_PREV -> dispatch(CMD_PREV)
            ACTION_NEXT -> dispatch(CMD_NEXT)
            ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "听书" }
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
                val nm = getSystemService(NotificationManager::class.java)
                nm?.notify(NOTIFICATION_ID, buildNotification(title, subtitle))
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        session?.isActive = false
        session?.release()
        session = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dispatch(command: String) {
        commandListener?.invoke(command)
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "听书播放",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "听书时的播放控制与进度"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun actionIntent(action: String): PendingIntent =
        PendingIntent.getService(
            this,
            action.hashCode(),
            Intent(this, TtsPlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun buildNotification(title: String, subtitle: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav_wave)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "上一章", actionIntent(ACTION_PREV))
            .addAction(0, "暂停/继续", actionIntent(ACTION_TOGGLE))
            .addAction(0, "下一章", actionIntent(ACTION_NEXT))
            .addAction(0, "关闭", actionIntent(ACTION_STOP))
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "tts_playback"
        private const val NOTIFICATION_ID = 2001

        const val ACTION_START = "com.xiaoswz.reader.tts.START"
        const val ACTION_STOP = "com.xiaoswz.reader.tts.STOP"
        const val ACTION_UPDATE = "com.xiaoswz.reader.tts.UPDATE"
        const val ACTION_TOGGLE = "com.xiaoswz.reader.tts.TOGGLE"
        const val ACTION_PREV = "com.xiaoswz.reader.tts.PREV"
        const val ACTION_NEXT = "com.xiaoswz.reader.tts.NEXT"

        const val CMD_TOGGLE = "toggle"
        const val CMD_PREV = "prev"
        const val CMD_NEXT = "next"

        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE = "subtitle"

        /** 阅读器在组合期注册；退出/切换时置空 */
        @Volatile
        var commandListener: ((String) -> Unit)? = null

        fun start(context: Context, title: String, subtitle: String) {
            val i = Intent(context, TtsPlaybackService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_SUBTITLE, subtitle)
            runCatching { context.startForegroundService(i) }
        }

        fun update(context: Context, title: String, subtitle: String) {
            val i = Intent(context, TtsPlaybackService::class.java)
                .setAction(ACTION_UPDATE)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_SUBTITLE, subtitle)
            runCatching { context.startService(i) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, TtsPlaybackService::class.java)) }
        }
    }
}
