
package com.clapfinder.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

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
            ClapFinderScreen(
                isListening = listening,
                onStart = { requestPermissionsAndStart() },
                onStop = { stopClapService() }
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

        ContextCompat.startForegroundService(this, intent)
        listening = true
    }

    private fun stopClapService() {
        val intent = Intent(this, ClapListeningService::class.java).apply {
            action = ClapListeningService.ACTION_STOP
        }

        startService(intent)
        listening = false
    }

    override fun onDestroy() {
        super.onDestroy()
    }
}

@Composable
fun ClapFinderScreen(
    isListening: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0B1020)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "CLAP FINDER",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    "Find your phone with a clap",
                    color = Color.LightGray
                )

                Spacer(Modifier.height(55.dp))

                Icon(
                    imageVector = if (isListening)
                        Icons.Default.Mic
                    else
                        Icons.Default.MicOff,
                    contentDescription = null,
                    tint = if (isListening)
                        Color(0xFF36E6A0)
                    else
                        Color.Gray,
                    modifier = Modifier.size(90.dp)
                )

                Spacer(Modifier.height(20.dp))

                Text(
                    text = if (isListening)
                        "Listening..."
                    else
                        "Clap detection is OFF",
                    color = Color.White,
                    fontSize = 18.sp
                )

                Spacer(Modifier.height(35.dp))

                Button(
                    onClick = {
                        if (isListening) onStop() else onStart()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF36C98F)
                    )
                ) {
                    Text(
                        text = if (isListening)
                            "STOP LISTENING"
                        else
                            "START LISTENING",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(25.dp))

                Text(
                    "Clap Finder • Version 1.0",
                    color = Color.Gray,
                    fontSize = 12.sp
                )
            }
        }
    }
}
