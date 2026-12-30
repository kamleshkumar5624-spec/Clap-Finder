
package com.clapfinder.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.GraphicEq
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

class MainActivity : ComponentActivity() {

    private var listening by mutableStateOf(false)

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var showHome by remember { mutableStateOf(false) }

            ClapFinderApp(
                showHome = showHome,
                isListening = listening,
                onGetStarted = { showHome = true },
                onStart = { requestPermissionsAndStart() },
                onStop = { stopClapService() },
                onStopAlarm = { stopAlarmOnly() }
            )
        }
    }

    private fun requestPermissionsAndStart() {
        val permissions = mutableListOf(
            Manifest.permission.RECORD_AUDIO
        )

        if (Build.VERSION.SDK_INT >= 33) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        permissionLauncher.launch(permissions.toTypedArray())
    }

    private fun startClapService() {
        val intent = Intent(this, ClapListeningService::class.java).apply {
            action = ClapListeningService.ACTION_START
        }

        try {
            ContextCompat.startForegroundService(this, intent)
            listening = true
        } catch (e: Exception) {
            listening = false
        }
    }

    private fun stopAlarmOnly() {
        val intent = Intent(this, ClapListeningService::class.java).apply {
            action = ClapListeningService.ACTION_STOP_ALARM
        }

        try {
            startService(intent)
        } catch (_: Exception) {
        }
    }

    private fun stopClapService() {
        val intent = Intent(this, ClapListeningService::class.java).apply {
            action = ClapListeningService.ACTION_STOP
        }

        startService(intent)
        listening = false
    }
}

@Composable
fun ClapFinderApp(
    showHome: Boolean,
    isListening: Boolean,
    onGetStarted: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onStopAlarm: () -> Unit
) {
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
                if (showHome) {
                    HomeScreen(
                        isListening = isListening,
                        onStart = onStart,
                        onStop = onStop,
                        onStopAlarm = onStopAlarm
                    )
                } else {
                    WelcomeScreen(onGetStarted)
                }
            }
        }
    }
}

@Composable
fun WelcomeScreen(onGetStarted: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(Modifier.weight(0.5f))

        Box(
            modifier = Modifier
                .size(150.dp)
                .background(Color(0xFF173B3C), CircleShape)
                .border(1.dp, Green.copy(alpha = 0.5f), CircleShape),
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

        Spacer(Modifier.weight(0.7f))

        Button(
            onClick = onGetStarted,
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .border(
                    1.dp,
                    Green.copy(alpha = 0.5f),
                    RoundedCornerShape(20.dp)
                ),
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF176C55)
            )
        ) {
            Text(
                "GET STARTED  →",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }

        Spacer(Modifier.height(22.dp))

        Text(
            "CLAP FINDER  •  VERSION 1.0",
            color = Color(0xFF63758B),
            fontSize = 11.sp
        )

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun HomeScreen(
    isListening: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onStopAlarm: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(45.dp))

        Text(
            "CLAP FINDER",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.5.sp
        )

        Spacer(Modifier.height(8.dp))

        Text(
            "Find your phone with a clap",
            color = Muted,
            fontSize = 14.sp
        )

        Spacer(Modifier.weight(1f))

        Box(
            modifier = Modifier
                .size(170.dp)
                .background(
                    if (isListening) Color(0xFF123D35)
                    else Color(0xFF172638),
                    CircleShape
                )
                .border(
                    2.dp,
                    if (isListening) Green else Color(0xFF53657A),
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
            if (isListening) "LISTENING..."
            else "READY TO FIND YOUR PHONE?",
            color = if (isListening) Green else Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(12.dp))

        Text(
            if (isListening)
                "Clap detection is active."
            else
                "Tap the button below to activate clap detection.",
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
                    "STOP ALARM",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(12.dp))
        }

        Button(
            onClick = {
                if (isListening) onStop() else onStart()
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
                if (isListening) "STOP LISTENING"
                else "START LISTENING",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(12.dp))

        if (isListening) {
            Text(
                "Stop Alarm silences the sound. Listening continues.",
                color = Muted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        }

        Spacer(Modifier.weight(1f))

        Text(
            "Clap Finder • Version 1.0",
            color = Color(0xFF63758B),
            fontSize = 12.sp
        )

        Spacer(Modifier.height(20.dp))
    }
}
