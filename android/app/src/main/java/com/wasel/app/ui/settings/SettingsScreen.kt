package com.wasel.app.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wasel.app.data.Repository

@Composable
fun SettingsScreen() {
    val profile by Repository.profile.collectAsState()
    val token by Repository.fcmToken.collectAsState()
    val ws by Repository.wsConnected.collectAsState()
    val result by Repository.testResult.collectAsState()
    var server by remember { mutableStateOf(Repository.serverUrlState.value) }
    val context = LocalContext.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("الملف الشخصي", style = MaterialTheme.typography.titleMedium)
        profile?.let {
            Text("الاسم: ${it.display_name}")
            Text("المعرّف: @${it.handle}")
            Text("المعرّف الفريد: ${it.id}")
        }

        Text("اتصال الخادم", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = server,
            onValueChange = { server = it },
            label = { Text("عنوان REST API") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { Repository.saveServerUrl(server) }) { Text("حفظ العنوان وإعادة الاتصال") }
        Text("حالة WebSocket: ${if (ws) "متصل" else "غير متصل"}")

        Text("إشعارات Firebase (FCM)", style = MaterialTheme.typography.titleMedium)
        Text("معرّف الجهاز (Registration Token):", style = MaterialTheme.typography.labelSmall)
        Text(
            token.ifBlank { "قيد الإنشاء — تأكد من اتصال الإنترنت وأعد فتح التطبيق" },
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFFF0F2F5))
                .padding(8.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { copyToken(context, token) }) { Text("نسخ المعرّف") }
            Button(onClick = { Repository.testPush() }) { Text("إرسال إشعار تجريبي") }
        }
        if (result.isNotBlank()) Text(result)

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { Repository.logout() }) { Text("تسجيل الخروج") }
    }
}

private fun copyToken(context: Context, token: String) {
    if (token.isBlank()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("fcm_token", token))
}
