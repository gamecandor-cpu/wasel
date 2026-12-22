package com.wasel.app.call

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wasel.app.MainActivity
import com.wasel.app.data.Repository

/** Full-screen incoming-call screen launched from the FCM high-priority notification. */
class IncomingCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val callId = intent.getStringExtra("callId").orEmpty()
        val callerId = intent.getStringExtra("callerId").orEmpty()
        val callerName = intent.getStringExtra("callerName") ?: "متصل"
        val mode = intent.getStringExtra("mode") ?: "voice"

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B1220)) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = callerName,
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (mode == "video") "مكالمة فيديو واردة" else "مكالمة صوتية واردة",
                            color = Color(0xFFB8C2D6),
                            fontSize = 16.sp
                        )
                        Spacer(Modifier.height(72.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            CallAction(
                                label = "رفض",
                                container = Color(0xFFDC2626),
                                onClick = {
                                    Repository.rejectCall(callId, callerId)
                                    finish()
                                }
                            )
                            CallAction(
                                label = "رد",
                                container = Color(0xFF16A34A),
                                onClick = { answer(callId) }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun answer(callId: String) {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                putExtra("answerCall", callId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        )
        finish()
    }
}

@Composable
private fun CallAction(label: String, container: Color, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = container, contentColor = Color.White),
        modifier = Modifier.size(76.dp)
    ) {
        Text(label, fontWeight = FontWeight.Bold)
    }
}
