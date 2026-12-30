
package com.clapfinder.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import kotlin.math.sqrt

class ClapListeningService : Service() {

    private var audioRecord: AudioRecord? = null
    @Volatile private var isRunning = false
    private var listeningThread: Thread? = null

    private val alarmHandler = Handler(Looper.getMainLooper())
    private var toneGenerator: ToneGenerator? = null
    private var alarmUntil = 0L
    private var alarmRunnable: Runnable? = null

    private var lastClapTime = 0L

    companion object {
    const val CHANNEL_ID = "clap_finder_channel"

    const val ACTION_START = "START_LISTENING"

    const val ACTION_STOP = "STOP_LISTENING"

    const val ACTION_STOP_ALARM = "STOP_ALARM"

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

        when (intent?.action ?: ACTION_START) {

    ACTION_STOP_ALARM -> {
        alarmHandler.post {
            stopAlarm()
        }
    }

    ACTION_STOP -> {
        stopListening()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    ACTION_START -> {
        startForeground(1, createNotification())
        startListening()
    }
}

        return START_STICKY
    }

    private fun startListening() {
        if (isRunning) return

        val sampleRate = 16000
        val frameSize = 320

        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (minBuffer <= 0) {
            Log.e(TAG, "Invalid microphone buffer")
            stopSelf()
            return
        }

        try {
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, frameSize * 2 * 4)
            )

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                stopSelf()
                return
            }

            audioRecord = recorder
            recorder.startRecording()
            isRunning = true

            listeningThread = Thread {
                Process.setThreadPriority(
                    Process.THREAD_PRIORITY_AUDIO
                )

                val buffer = ShortArray(frameSize)
                var noiseFloor = 500.0

                while (isRunning) {
                    val read = recorder.read(
                        buffer,
                        0,
                        buffer.size
                    )

                    if (read != frameSize) continue

                    var sum = 0.0
                    var peak = 0
                    var zeroCrossings = 0
                    var differenceEnergy = 0.0

                    for (i in 0 until read) {
                        val value = buffer[i].toInt()
                        val absolute = kotlin.math.abs(value)

                        if (absolute > peak) {
                            peak = absolute
                        }

                        sum += value.toDouble() * value

                        if (i > 0) {
                            val previous = buffer[i - 1].toInt()

                            if ((value >= 0 && previous < 0) ||
                                (value < 0 && previous >= 0)
                            ) {
                                zeroCrossings++
                            }

                            val difference =
                                (value - previous).toDouble()

                            differenceEnergy +=
                                difference * difference
                        }
                    }

                    val rms = sqrt(sum / read)
                    val crest = peak / (rms + 1.0)
                    val zeroCrossingRate =
                        zeroCrossings.toDouble() / read

                    val highFrequencyRatio =
                        differenceEnergy / (sum + 1.0)

                    // धीरे-धीरे background noise का स्तर सीखें
                    if (rms < 2500) {
                        noiseFloor =
                            noiseFloor * 0.95 + rms * 0.05
                    }

                    val threshold =
                        maxOf(2600.0, noiseFloor * 4.5)

                    val clapDetected =
                        rms > threshold &&
                        peak > 10000 &&
                        crest > 2.0 &&
                        zeroCrossingRate > 0.08 &&
                        highFrequencyRatio > 0.35

                    if (clapDetected) {
                        val now = SystemClock.elapsedRealtime()

                        if (now - lastClapTime > 900) {
                            lastClapTime = now

                            Log.d(TAG, "Possible clap detected")

                            alarmHandler.post {
                                startAlarm()
                            }
                        }
                    }
                }
            }.apply {
                name = "ClapDetectionThread"
                start()
            }

        } catch (e: Exception) {
            Log.e(TAG, "Microphone error", e)
            stopListening()
            stopSelf()
        }
    }

    private fun startAlarm() {
        // हर नई ताली पर अलार्म की अवधि फिर से 2 मिनट करें
        alarmUntil = SystemClock.elapsedRealtime() + 120000L

        if (alarmRunnable != null) return

        try {
            toneGenerator = ToneGenerator(
                AudioManager.STREAM_ALARM,
                100
            )

            val task = object : Runnable {
                override fun run() {
                    if (SystemClock.elapsedRealtime() >= alarmUntil) {
                        stopAlarm()
                        return
                    }

                    try {
                        toneGenerator?.startTone(
                            ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
                            1800
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Alarm tone error", e)
                    }

                    alarmHandler.postDelayed(this, 2000)
                }
            }

            alarmRunnable = task
            task.run()

        } catch (e: Exception) {
            Log.e(TAG, "Alarm error", e)
            stopAlarm()
        }
    }

    private fun stopAlarm() {
        alarmRunnable?.let {
            alarmHandler.removeCallbacks(it)
        }

        alarmRunnable = null

        try {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        } catch (_: Exception) {
        }

        toneGenerator = null
        alarmUntil = 0L
    }

    private fun stopListening() {
        isRunning = false

        stopAlarm()

        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }

        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }

        audioRecord = null
        listeningThread = null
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
                .setSmallIcon(
                    android.R.drawable.ic_lock_silent_mode_off
                )
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Clap Finder is active")
                .setContentText("Listening for a clap")
                .setSmallIcon(
                    android.R.drawable.ic_lock_silent_mode_off
                )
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
