
package com.clapfinder.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import kotlin.math.abs
import kotlin.math.sqrt

class ClapListeningService : Service() {

    private var audioRecord: AudioRecord? = null

    @Volatile
    private var isRunning = false

    @Volatile
    private var alarmActive = false

    @Volatile
    private var suppressUntil = 0L

    private var listeningThread: Thread? = null

    private val alarmHandler = Handler(Looper.getMainLooper())

    private var ringtone: Ringtone? = null
    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null

    private var alarmUntil = 0L
    private var alarmRunnable: Runnable? = null

    private var lastClapTime = 0L

    companion object {
        const val CHANNEL_ID = "clap_finder_channel"
        const val ACTION_START = "START_LISTENING"
        const val ACTION_STOP = "STOP_LISTENING"
        const val ACTION_STOP_ALARM = "STOP_ALARM"

        private const val TAG = "ClapFinder"
        private const val PREFS = "clap_finder_settings"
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
                getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit()
                    .putBoolean("listening_enabled", true)
                    .apply()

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
                maxOf(minBuffer, frameSize * 8)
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
                var previousRms = 0.0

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
                        val absolute = abs(value)

                        if (absolute > peak) {
                            peak = absolute
                        }

                        sum += value.toDouble() * value

                        if (i > 0) {
                            val previous = buffer[i - 1].toInt()

                            if (
                                (value >= 0 && previous < 0) ||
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

                    val zcr =
                        zeroCrossings.toDouble() / read

                    val highFrequencyRatio =
                        differenceEnergy / (sum + 1.0)

                    // Background noise धीरे-धीरे सीखें
                    if (rms < 1800) {
                        noiseFloor =
                            noiseFloor * 0.97 + rms * 0.03
                    }

                    val threshold =
                        maxOf(2400.0, noiseFloor * 3.8)

                    // ताली में अचानक तेज आवाज आने की जाँच
                    val suddenRise =
                        rms > maxOf(
                            previousRms * 1.55,
                            1400.0
                        )

                    previousRms = rms

                    val possibleClap =
                        rms > threshold &&
                        peak > 9000 &&
                        crest > 2.7 &&
                        zcr > 0.10 &&
                        highFrequencyRatio > 0.45 &&
                        suddenRise

                    if (!possibleClap) continue

                    val now = SystemClock.elapsedRealtime()

                    // अलार्म की आवाज को नई ताली न समझें
                    if (alarmActive) continue

                    // STOP ALARM के तुरंत बाद पुरानी आवाज को अनदेखा करें
                    if (now < suppressUntil) continue

                    if (now - lastClapTime > 1100) {

                        lastClapTime = now

                        Log.d(TAG, "Possible clap detected")

                        alarmHandler.post {
                            startAlarm()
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

        alarmUntil =
            SystemClock.elapsedRealtime() + 120000L

        if (alarmActive) return

        alarmActive = true

        try {
            val prefs = getSharedPreferences(
                PREFS,
                MODE_PRIVATE
            )

            val savedUri = prefs.getString(
                "ringtone_uri",
                null
            )

            val selectedUri = savedUri?.let {
                Uri.parse(it)
            } ?: RingtoneManager.getDefaultUri(
                RingtoneManager.TYPE_ALARM
            )

            ringtone = RingtoneManager.getRingtone(
                this,
                selectedUri
            )

            ringtone?.let {
                it.audioAttributes =
                    android.media.AudioAttributes.Builder()
                        .setUsage(
                            android.media.AudioAttributes.USAGE_ALARM
                        )
                        .setContentType(
                            android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .build()

                if (Build.VERSION.SDK_INT >= 28) {
                    it.isLooping = true
                }

                it.play()
            }

            // Backup tone यदि चुनी हुई ringtone उपलब्ध न हो
            if (ringtone == null) {
                toneGenerator = ToneGenerator(
                    AudioManager.STREAM_ALARM,
                    100
                )
                toneGenerator?.startTone(
                    ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
                    1800
                )
            }

            val vibrationEnabled = prefs.getBoolean(
                "vibration_enabled",
                true
            )

            if (vibrationEnabled) {
                startVibration()
            }

            val task = object : Runnable {
                override fun run() {

                    if (
                        !alarmActive ||
                        SystemClock.elapsedRealtime() >= alarmUntil
                    ) {
                        stopAlarm()
                        return
                    }

                    // पुराने Android versions पर ringtone दोबारा चलाएँ
                    if (
                        Build.VERSION.SDK_INT < 28 &&
                        ringtone?.isPlaying != true
                    ) {
                        ringtone?.play()
                    }

                    alarmHandler.postDelayed(this, 2500)
                }
            }

            alarmRunnable = task
            alarmHandler.postDelayed(task, 2500)

        } catch (e: Exception) {
            Log.e(TAG, "Alarm error", e)
            stopAlarm()
        }
    }

    private fun startVibration() {
        try {
            vibrator = getSystemService(
                Context.VIBRATOR_SERVICE
            ) as Vibrator

            val pattern = longArrayOf(
                0, 500, 350, 500, 700
            )

            if (Build.VERSION.SDK_INT >= 26) {
                vibrator?.vibrate(
                    VibrationEffect.createWaveform(
                        pattern,
                        0
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }

        } catch (e: Exception) {
            Log.e(TAG, "Vibration error", e)
        }
    }

    private fun stopAlarm() {

        alarmRunnable?.let {
            alarmHandler.removeCallbacks(it)
        }

        alarmRunnable = null
        alarmActive = false

        // थोड़ी देर तक alarm की बची हुई आवाज ignore करें
        suppressUntil =
            SystemClock.elapsedRealtime() + 1200L

        try {
            ringtone?.stop()
        } catch (_: Exception) {
        }

        ringtone = null

        try {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        } catch (_: Exception) {
        }

        toneGenerator = null

        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }

        vibrator = null
        alarmUntil = 0L
    }

    private fun stopListening() {

        isRunning = false

        stopAlarm()

        getSharedPreferences(PREFS, MODE_PRIVATE)
            .edit()
            .putBoolean("listening_enabled", false)
            .apply()

        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }

        listeningThread?.interrupt()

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

        return if (Build.VERSION.SDK_INT >= 26) {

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
