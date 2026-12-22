package com.wasel.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.wasel.app.data.Repository
import com.wasel.app.fcm.FcmChannels
import com.wasel.app.ui.WaselApp

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions are requested again lazily when a feature needs them */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FcmChannels.ensure(this)
        intent?.takeIf { it.hasExtra("answerCall") }?.let {
            Repository.answerCall(
                it.getStringExtra("answerCall").orEmpty(),
                it.getStringExtra("callerId").orEmpty(),
                it.getStringExtra("mode") ?: "voice"
            )
        }

        val perms = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF0084FF),
                    background = Color.White,
                    surface = Color(0xFFF0F2F5),
                    onPrimary = Color.White,
                    onBackground = Color(0xFF050505)
                )
            ) {
                WaselApp()
            }
        }
    }
}
