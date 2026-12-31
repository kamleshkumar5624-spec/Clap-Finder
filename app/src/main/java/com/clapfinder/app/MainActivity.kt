
package com.clapfinder.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

private val Background = Color(0xFF080E1C)
private val Green = Color(0xFF39E6A0)
private val Muted = Color(0xFF9AA8BA)

private const val PREFS = "clap_finder_settings"
private const val APP_VERSION = "1.1.0"

class MainActivity : ComponentActivity() {

    private val prefs by lazy {
        getSharedPreferences(PREFS, MODE_PRIVATE)
    }

    private var listening by mutableStateOf(false)
    private var setupComplete by mutableStateOf(false)
    private var language by mutableStateOf("en")
    private var vibrationEnabled by mutableStateOf(true)
    private var ringtoneTitle by mutableStateOf("Default alarm")

    private var previewRingtone: Ringtone? = null

    private val permissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->

            val micAllowed =
                permissions[Manifest.permission.RECORD_AUDIO] == true ||
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

            if (micAllowed) {
                startClapService()
            }
        }

    private val ringtonePickerLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->

            if (result.resultCode == RESULT_OK) {

                val pickedUri =
                    result.data?.getParcelableExtra<Uri>(
                        RingtoneManager.EXTRA_RINGTONE_PICKED_URI
                    )

                val finalUri = pickedUri
                    ?: RingtoneManager.getDefaultUri(
                        RingtoneManager.TYPE_ALARM
                    )

                prefs.edit()
                    .putString("ringtone_uri", finalUri.toString())
                    .apply()

                ringtoneTitle =
                    RingtoneManager.getRingtone(
                        this,
                        finalUri
                    )?.getTitle(this) ?: "Default alarm"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setupComplete = prefs.getBoolean(
            "setup_complete",
            false
        )

        listening = prefs.getBoolean(
            "listening_enabled",
            false
        )

        language = prefs.getString(
            "language",
            "en"
        ) ?: "en"

        vibrationEnabled = prefs.getBoolean(
            "vibration_enabled",
            true
        )

        val savedUri = prefs.getString(
            "ringtone_uri",
            null
        )

        val uri = savedUri?.let {
            Uri.parse(it)
        } ?: RingtoneManager.getDefaultUri(
            RingtoneManager.TYPE_ALARM
        )

        ringtoneTitle =
            RingtoneManager.getRingtone(
                this,
                uri
            )?.getTitle(this) ?: "Default alarm"

        setContent {
            ClapFinderApp(
                showHome = setupComplete,
                isListening = listening,
                language = language,
                ringtoneTitle = ringtoneTitle,
                vibrationEnabled = vibrationEnabled,

                onGetStarted = {
                    prefs.edit()
                        .putBoolean("setup_complete", true)
                        .apply()

                    setupComplete = true
                },

                onStart = {
                    requestPermissionsAndStart()
                },

                onStop = {
                    stopClapService()
                },

                onStopAlarm = {
                    stopAlarmOnly()
                },

                onChooseRingtone = {
                    openRingtonePicker()
                },

                onPreviewRingtone = {
                    previewSelectedRingtone()
                },

                onLanguageChange = { newLanguage ->
                    language = newLanguage

                    prefs.edit()
                        .putString("language", newLanguage)
                        .apply()
                },

                onVibrationChange = { enabled ->
                    vibrationEnabled = enabled

                    prefs.edit()
                        .putBoolean("vibration_enabled", enabled)
                        .apply()
                }
            )
        }
    }

    private fun requestPermissionsAndStart() {
        val permissions = mutableListOf(
            Manifest.permission.RECORD_AUDIO
        )

        if (Build.VERSION.SDK_INT >= 33) {
            permissions.add(
                Manifest.permission.POST_NOTIFICATIONS
            )
        }

        permissionLauncher.launch(
            permissions.toTypedArray()
        )
    }

    private fun startClapService() {
        val intent = Intent(
            this,
            ClapListeningService::class.java
        ).apply {
            action = ClapListeningService.ACTION_START
        }

        try {
            ContextCompat.startForegroundService(
                this,
                intent
            )

            listening = true

        } catch (_: Exception) {
            listening = false
        }
    }

    private fun stopAlarmOnly() {
        val intent = Intent(
            this,
            ClapListeningService::class.java
        ).apply {
            action = ClapListeningService.ACTION_STOP_ALARM
        }

        try {
            startService(intent)
        } catch (_: Exception) {
        }
    }

    private fun stopClapService() {
        val intent = Intent(
            this,
            ClapListeningService::class.java
        ).apply {
            action = ClapListeningService.ACTION_STOP
        }

        try {
            startService(intent)
        } catch (_: Exception) {
        }

        listening = false

        prefs.edit()
            .putBoolean("listening_enabled", false)
            .apply()
    }

    private fun openRingtonePicker() {
        val savedUri = prefs.getString(
            "ringtone_uri",
            null
        )

        val currentUri = savedUri?.let {
            Uri.parse(it)
        } ?: RingtoneManager.getDefaultUri(
            RingtoneManager.TYPE_ALARM
        )

        val intent = Intent(
            RingtoneManager.ACTION_RINGTONE_PICKER
        ).apply {

            putExtra(
                RingtoneManager.EXTRA_RINGTONE_TYPE,
                RingtoneManager.TYPE_ALARM
            )

            putExtra(
                RingtoneManager.EXTRA_RINGTONE_TITLE,
                "Choose Clap Finder Ringtone"
            )

            putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                currentUri
            )

            putExtra(
                RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                RingtoneManager.getDefaultUri(
                    RingtoneManager.TYPE_ALARM
                )
            )

            putExtra(
                RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT,
                true
            )

            putExtra(
                RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,
                false
            )
        }

        ringtonePickerLauncher.launch(intent)
    }

    private fun previewSelectedRingtone() {
        try {
            previewRingtone?.stop()

            val savedUri = prefs.getString(
                "ringtone_uri",
                null
            )

            val uri = savedUri?.let {
                Uri.parse(it)
            } ?: RingtoneManager.getDefaultUri(
                RingtoneManager.TYPE_ALARM
            )

            previewRingtone =
                RingtoneManager.getRingtone(
                    this,
                    uri
                )

            previewRingtone?.play()

        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        try {
            previewRingtone?.stop()
        } catch (_: Exception) {
        }

        super.onDestroy()
    }
}

@Composable
fun ClapFinderApp(
    showHome: Boolean,
    isListening: Boolean,
    language: String,
    ringtoneTitle: String,
    vibrationEnabled: Boolean,
    onGetStarted: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onStopAlarm: () -> Unit,
    onChooseRingtone: () -> Unit,
    onPreviewRingtone: () -> Unit,
    onLanguageChange: (String) -> Unit,
    onVibrationChange: (Boolean) -> Unit
) {
    var showSettings by remember {
        mutableStateOf(false)
    }

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Background
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF101E32),
                                Background,
                                Color(0xFF071A20)
                            )
                        )
                    )
            ) {
                if (!showHome) {
                    WelcomeScreen(
                        onGetStarted = onGetStarted
                    )
                } else if (showSettings) {
                    SettingsScreen(
                        language = language,
                        ringtoneTitle = ringtoneTitle,
                        vibrationEnabled = vibrationEnabled,
                        onBack = {
                            showSettings = false
                        },
                        onChooseRingtone = onChooseRingtone,
                        onPreviewRingtone = onPreviewRingtone,
                        onLanguageChange = onLanguageChange,
                        onVibrationChange = onVibrationChange
                    )
                } else {
                    HomeScreen(
                        isListening = isListening,
                        language = language,
                        onStart = onStart,
                        onStop = onStop,
                        onStopAlarm = onStopAlarm,
                        onSettings = {
                            showSettings = true
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(150.dp)
                .background(
                    Color(0xFF173B3C),
                    CircleShape
                )
                .border(
                    1.dp,
                    Green.copy(alpha = 0.5f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = "Sound waves",
                tint = Green,
                modifier = Modifier.size(90.dp)
            )
        }

        Spacer(Modifier.height(38.dp))

        Text(
            "CLAP FINDER",
            color = Color.White,
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp
        )

        Spacer(Modifier.height(14.dp))

        Text(
            "Your phone is just one clap away.",
            color = Muted,
            fontSize = 16.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(12.dp))

        Text(
            "Find your misplaced phone with a simple clap.",
            color = Color(0xFF78899F),
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(45.dp))

        Button(
            onClick = onGetStarted,
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF176C55)
            )
        ) {
            Text(
                "GET STARTED  →",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(22.dp))

        Text(
            "CLAP FINDER • VERSION $APP_VERSION",
            color = Color(0xFF63758B),
            fontSize = 11.sp
        )
    }
}

@Composable
fun HomeScreen(
    isListening: Boolean,
    language: String,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onStopAlarm: () -> Unit,
    onSettings: () -> Unit
) {
    val hindi = language == "hi"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "CLAP FINDER",
                color = Color.White,
                fontSize = 25.sp,
                fontWeight = FontWeight.ExtraBold
            )

            IconButton(onClick = onSettings) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = Green,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Text(
            if (hindi)
                "ताली बजाकर अपना फोन खोजें"
            else
                "Find your phone with a clap",
            color = Muted,
            fontSize = 14.sp
        )

        Spacer(Modifier.weight(1f))

        Box(
            modifier = Modifier
                .size(170.dp)
                .background(
                    if (isListening)
                        Color(0xFF123D35)
                    else
                        Color(0xFF172638),
                    CircleShape
                )
                .border(
                    2.dp,
                    if (isListening) Green
                    else Color(0xFF53657A),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isListening)
                    Icons.Default.Mic
                else
                    Icons.Default.MicOff,
                contentDescription = "Microphone",
                tint = if (isListening) Green else Muted,
                modifier = Modifier.size(85.dp)
            )
        }

        Spacer(Modifier.height(28.dp))

        Text(
            if (isListening) {
                if (hindi) "सुन रहा है..." else "LISTENING..."
            } else {
                if (hindi) "फोन खोजने के लिए तैयार?"
                else "READY TO FIND YOUR PHONE?"
            },
            color = if (isListening) Green else Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(12.dp))

        Text(
            if (isListening) {
                if (hindi)
                    "ताली की आवाज़ का इंतज़ार है।"
                else
                    "Waiting for a clap."
            } else {
                if (hindi)
                    "नीचे दिए बटन से सुनना शुरू करें।"
                else
                    "Tap below to activate clap detection."
            },
            color = Muted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(30.dp))

        if (isListening) {
            Button(
                onClick = onStopAlarm,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFB94C55)
                )
            ) {
                Text(
                    if (hindi) "अलार्म बंद करें"
                    else "STOP ALARM",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(12.dp))
        }

        Button(
            onClick = {
                if (isListening) onStop()
                else onStart()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isListening)
                    Color(0xFF34445A)
                else
                    Color(0xFF16845F)
            )
        ) {
            Text(
                if (isListening) {
                    if (hindi) "सुनना बंद करें"
                    else "STOP LISTENING"
                } else {
                    if (hindi) "सुनना शुरू करें"
                    else "START LISTENING"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.weight(1f))

        Text(
            "Clap Finder • Version $APP_VERSION",
            color = Color(0xFF63758B),
            fontSize = 12.sp
        )

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun SettingsScreen(
    language: String,
    ringtoneTitle: String,
    vibrationEnabled: Boolean,
    onBack: () -> Unit,
    onChooseRingtone: () -> Unit,
    onPreviewRingtone: () -> Unit,
    onLanguageChange: (String) -> Unit,
    onVibrationChange: (Boolean) -> Unit
) {
    val hindi = language == "hi"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(22.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                  Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = Green
                )
            }

            Text(
                if (hindi) "सेटिंग्स" else "Settings",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(20.dp))

        // Ringtone Setting
        SettingCard {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = Green
                )

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (hindi) "रिंगटोन" else "Ringtone",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        ringtoneTitle,
                        color = Muted,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onChooseRingtone,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF176C55)
                    )
                ) {
                    Text(if (hindi) "बदलें" else "CHANGE")
                }

                OutlinedButton(
                    onClick = onPreviewRingtone,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = null
                    )

                    Text(if (hindi) "सुनें" else "PREVIEW")
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Vibration Setting
        SettingCard {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Vibration,
                    contentDescription = null,
                    tint = Green
                )

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (hindi) "वाइब्रेशन" else "Vibration",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        if (vibrationEnabled) {
                            if (hindi) "चालू" else "ON"
                        } else {
                            if (hindi) "बंद" else "OFF"
                        },
                        color = Muted,
                        fontSize = 12.sp
                    )
                }

                Switch(
                    checked = vibrationEnabled,
                    onCheckedChange = onVibrationChange
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Language Setting
        SettingCard {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Language,
                    contentDescription = null,
                    tint = Green
                )

                Spacer(Modifier.width(12.dp))

                Text(
                    if (hindi) "भाषा" else "Language",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        onLanguageChange("en")
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (language == "en")
                            Color(0xFF176C55)
                        else
                            Color(0xFF26364A)
                    )
                ) {
                    Text("English")
                }

                Button(
                    onClick = {
                        onLanguageChange("hi")
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (language == "hi")
                            Color(0xFF176C55)
                        else
                            Color(0xFF26364A)
                    )
                ) {
                    Text("हिन्दी")
                }
            }
        }

        Spacer(Modifier.weight(1f))

        HorizontalDivider(
            color = Color(0xFF26364A)
        )

        Spacer(Modifier.height(16.dp))

        Text(
            if (hindi) "ऐप वर्जन" else "APP VERSION",
            color = Muted,
            fontSize = 12.sp
        )

        Text(
            APP_VERSION,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun SettingCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color(0xFF172638),
                RoundedCornerShape(18.dp)
            )
            .border(
                1.dp,
                Color(0xFF30445B),
                RoundedCornerShape(18.dp)
            )
            .padding(16.dp),
        content = content
    )
}
