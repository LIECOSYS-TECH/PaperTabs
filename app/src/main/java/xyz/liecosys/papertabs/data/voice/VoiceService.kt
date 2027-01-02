// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.reminder.NOTICE_BLUE
import xyz.liecosys.papertabs.widget.openAppIntent

private data class Shown(val isRecording: Boolean, val isPaused: Boolean, val seconds: Long, val isWaiting: Boolean = false)

class VoiceService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null
    private var lastStart = 0
    private var buttons: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        when (intent?.action) {
            PAUSE -> if (VoiceRecorder.live.value != null) VoiceRecorder.pause() else VoicePlayer.pause()
            RESUME -> if (VoiceRecorder.live.value != null) VoiceRecorder.resume() else VoicePlayer.play()
            STOP -> if (VoiceRecorder.live.value != null) VoiceRecorder.stop() else VoicePlayer.stop()
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.voice_note),
                NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
        )
        val shown = current()
        if (shown == null) {
            show(Shown(false, true, 0L))
            stopSelf(startId)
            return START_NOT_STICKY
        }
        show(shown)
        if (watching == null) {
            watching = scope.launch {
                combine(VoiceRecorder.live, VoicePlayer.now) { _, _ -> current() }.distinctUntilChanged().collect {
                    if (it == null) stopSelf(lastStart) else show(it)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun current(): Shown? {
        VoiceRecorder.live.value?.let { return Shown(true, it.isPaused, it.elapsedMs / 1000L, it.isWaiting) }
        val playing = VoicePlayer.now.value ?: return null
        if (!playing.isPlaying && playing.positionMs >= playing.durationMs) return null
        return if (playing.isPlaying || watching != null) Shown(false, !playing.isPlaying, 0L) else null
    }

    private fun listenToButtons(shown: Shown) {
        if (shown.isRecording) return dropButtons()
        val session = buttons ?: MediaSession(this, CHANNEL_ID).also {
            buttons = it
            it.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, getString(R.string.voice_note)).build())
            it.setCallback(Buttons)
        }
        val now = if (shown.isPaused) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP)
                .setState(now, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (shown.isPaused) 0f else 1f)
                .build()
        )
        session.isActive = true
    }

    private fun dropButtons() {
        buttons?.release()
        buttons = null
    }

    private object Buttons : MediaSession.Callback() {
        override fun onPlay() = VoicePlayer.play()
        override fun onPause() = VoicePlayer.pause()
        override fun onStop() = VoicePlayer.stop()
    }

    private fun show(shown: Shown) {
        listenToButtons(shown)
        fun action(name: String, label: Int) = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notification_note),
            getString(label),
            PendingIntent.getService(
                this,
                name.hashCode(),
                Intent(this, VoiceService::class.java).setAction(name),
                PendingIntent.FLAG_IMMUTABLE
            )
        ).build()
        val open = PendingIntent.getActivity(this, 0, openAppIntent(this), PendingIntent.FLAG_IMMUTABLE)
        val title = if (!shown.isRecording) {
            getString(R.string.voice_note)
        } else {
            getString(
                if (shown.isPaused) R.string.voice_paused_at else if (shown.isWaiting) R.string.voice_waiting_at
                else R.string.voice_recording_at,
                lengthText(shown.seconds * 1000L)
            )
        }
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_note)
            .setColor(NOTICE_BLUE)
            .setContentTitle(title)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                if (shown.isPaused) action(
                    RESUME,
                    if (shown.isRecording) R.string.voice_resume else R.string.voice_play
                ) else action(PAUSE, R.string.voice_pause)
            )
            .addAction(action(STOP, R.string.voice_stop))
            .build()
        val type =
            if (shown.isRecording) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        runCatching { startForeground(NOTIFICATION_ID, notification, type) }
            .recoverCatching { startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) }
    }

    override fun onDestroy() {
        dropButtons()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "voice_notes"
        private const val NOTIFICATION_ID = 7_302
        private const val PAUSE = "xyz.liecosys.papertabs.voice.PAUSE"
        private const val RESUME = "xyz.liecosys.papertabs.voice.RESUME"
        private const val STOP = "xyz.liecosys.papertabs.voice.STOP"

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, VoiceService::class.java)) }
        }
    }
}
