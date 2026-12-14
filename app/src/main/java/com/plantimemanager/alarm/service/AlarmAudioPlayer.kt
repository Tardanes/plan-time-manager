package com.plantimemanager.alarm.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Plays alarm audio strictly on [AudioAttributes.USAGE_ALARM] / [AudioManager.STREAM_ALARM],
 * using the system alarm volume independently of media, ringtone, or notification volumes.
 */
class AlarmAudioPlayer(
    private val context: Context
) {
    private val audioManager: AudioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val alarmAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var fallbackToneGenerator: ToneGenerator? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var fallbackToneRunnable: Runnable? = null

    @Volatile
    var isPlaying: Boolean = false
        private set

    fun getAudioAttributes(): AudioAttributes = alarmAudioAttributes

    @Synchronized
    fun start(ringtoneUriString: String? = null) {
        if (isPlaying) return
        requestAlarmAudioFocus()

        val candidates = buildCandidateUris(ringtoneUriString)
        for (uri in candidates) {
            if (tryStartMediaPlayer(uri)) {
                isPlaying = true
                return
            }
        }

        // Last-resort fallback on devices/emulators with no system ringtone files
        startFallbackToneGenerator()
        isPlaying = true
    }

    @Synchronized
    fun stop() {
        isPlaying = false
        stopFallbackToneGenerator()
        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) {
                    player.stop()
                }
            } catch (_: Throwable) {
            }
            try {
                player.reset()
                player.release()
            } catch (_: Throwable) {
            }
        }
        mediaPlayer = null
        abandonAlarmAudioFocus()
    }

    private fun buildCandidateUris(customUri: String?): List<Uri> {
        val list = mutableListOf<Uri>()
        if (!customUri.isNullOrBlank()) {
            runCatching { Uri.parse(customUri) }.getOrNull()?.let { list.add(it) }
        }
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { list.add(it) }
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { list.add(it) }
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { list.add(it) }
        return list.distinct()
    }

    private fun tryStartMediaPlayer(uri: Uri): Boolean {
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(alarmAudioAttributes)
            player.setDataSource(context.applicationContext, uri)
            player.isLooping = true
            player.setOnErrorListener { mp, what, extra ->
                Log.w(TAG, "MediaPlayer error ($what, $extra), falling back to ToneGenerator")
                runCatching { mp.release() }
                mediaPlayer = null
                startFallbackToneGenerator()
                true
            }
            player.prepare()
            player.start()
            mediaPlayer = player
            Log.i(TAG, "Started alarm playback on USAGE_ALARM using $uri")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to start MediaPlayer with $uri", t)
            runCatching { player.release() }
            false
        }
    }

    private fun startFallbackToneGenerator() {
        stopFallbackToneGenerator()
        try {
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            fallbackToneGenerator = tg
            val runnable = object : Runnable {
                override fun run() {
                    if (!isPlaying) return
                    try {
                        tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600)
                    } catch (_: Throwable) {
                    }
                    mainHandler.postDelayed(this, 1_100L)
                }
            }
            fallbackToneRunnable = runnable
            mainHandler.post(runnable)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start fallback ToneGenerator", t)
        }
    }

    private fun stopFallbackToneGenerator() {
        fallbackToneRunnable?.let { mainHandler.removeCallbacks(it) }
        fallbackToneRunnable = null
        fallbackToneGenerator?.let { tg ->
            runCatching { tg.stopTone() }
            runCatching { tg.release() }
        }
        fallbackToneGenerator = null
    }

    private fun requestAlarmAudioFocus() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAudioAttributes)
            .setWillPauseWhenDucked(false)
            .build()
        audioFocusRequest = request
        runCatching { audioManager.requestAudioFocus(request) }
    }

    private fun abandonAlarmAudioFocus() {
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        audioFocusRequest = null
    }

    companion object {
        private const val TAG = "AlarmAudioPlayer"
    }
}
