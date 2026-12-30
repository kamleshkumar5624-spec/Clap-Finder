package com.clapfinder.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.util.Log
import kotlin.math.sqrt

class ClapListeningService : Service() {

    private var audioRecord: AudioRecord? = null
    private var isRunning = false
    private var lastClapTime = 0L

    companion object {
        const val CHANNEL_ID = "clap_finder_channel"
        const val ACTION_START = "START_LISTENING"
        const val ACTION_STOP = "STOP_LISTENING"
        private const val TAG = "ClapFinder"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopListening()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            ACTION_START -> {
                startForeground(
                    1,
                    createNotification()
                )
                startListening()
            }
        }

        return START_NOT_STICKY
    }

    private fun startListening() {
        if (isRunning) return

        val sampleRate = 44100
        val bufferSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (bufferSize <= 0) {
            stopSelf()
            return
        }

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize * 2
            )

            val recorder = audioRecord ?: return

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                audioRecord = null
                stopSelf()
                return
            }

            recorder.startRecording()
            isRunning = true

            Thread {
                Process.setThreadPriority(
                    Process.THREAD_PRIORITY_AUDIO
                )

                val buffer = ShortArray(bufferSize / 2)

                while (isRunning) {
                    val read = recorder.read(
                        buffer,
                        0,
                        buffer.size
                    )

                    if (read > 0) {
                        var sum = 0.0

                        for (i in 0 until read) {
                            val value = buffer[i].toDouble()
                            sum += value * value
                        }

                        val rms = sqrt(sum / read)

                        if (rms > 7000) {
                            val now = System.currentTimeMillis()

                            if (now - lastClapTime > 1200) {
                                lastClapTime = now
                                playAlert()
                            }
                        }
                    }
                }
            }.start()

        } catch (e: Exception) {
            Log.e(TAG, "Microphone error", e)
            stopListening()
            stopSelf()
        }
    }

    private fun playAlert() {
        try {
            val tone = ToneGenerator(
                AudioManager.STREAM_ALARM,
                100
            )

            tone.startTone(
                ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
                1500
            )

            android.os.Handler(mainLooper).postDelayed({
                tone.release()
            }, 1800)

        } catch (e: Exception) {
            Log.e(TAG, "Alert error", e)
        }
    }

    private fun stopListening() {
        isRunning = false

        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }

        audioRecord?.release()
        audioRecord = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Clap Finder Listening",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Clap Finder is active")
                .setContentText("Listening for a clap")
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Clap Finder is active")
                .setContentText("Listening for a clap")
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setOngoing(true)
                .build()
        }
    }

    override fun onDestroy() {
        stopListening()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
