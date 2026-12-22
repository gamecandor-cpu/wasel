package com.wasel.app.ui.calls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.wasel.app.data.Repository
import com.wasel.app.model.CallLogDto
import com.wasel.app.model.UserDto
import com.wasel.app.webrtc.CallManager

@Composable
fun CallsScreen() {
    val items by Repository.calls.collectAsState()
    val active by Repository.activeCall.collectAsState()
    var showNew by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showNew = true }) {
                Icon(Icons.Default.Add, contentDescription = "اتصال جديد")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            active?.let { ActiveCallCard(it) }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("سجل المكالمات فارغ")
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
                ) {
                    items(items) { c -> CallRow(c) }
                }
            }
        }
    }

    if (showNew) {
        NewCallDialog(onDismiss = { showNew = false })
    }
}

@Composable
private fun ActiveCallCard(call: CallLogDto) {
    var micOn by remember { mutableStateOf(true) }
    val callState by CallManager.state.collectAsState()
    val statusLabel = when (callState) {
        CallManager.State.CONNECTED -> "متصل الآن"
        CallManager.State.INCOMING -> "مكالمة واردة…"
        CallManager.State.ENDED -> "انتهت المكالمة"
        CallManager.State.OUTGOING -> "يرن الطرف الآخر…"
        else -> "جارٍ الاتصال…"
    }
    Card(Modifier.fillMaxWidth().padding(12.dp)) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$statusLabel: ${call.calleeIdOrShort()}")
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                IconButton(onClick = { micOn = CallManager.toggleMic() }) {
                    Icon(if (micOn) Icons.Default.Mic else Icons.Default.MicOff, contentDescription = "كتم الصوت")
                }
                IconButton(onClick = { Repository.endCall("ended") }) {
                    Icon(Icons.Default.CallEnd, contentDescription = "إنهاء", tint = Color(0xFFDC2626))
                }
            }
        }
    }
}

private fun CallLogDto.calleeIdOrShort(): String =
    (callee_id ?: caller_id).take(8)

@Composable
private fun CallRow(call: CallLogDto) {
    ListItem(
        leadingContent = {
            Icon(
                if (call.mode == "video") Icons.Default.Videocam else Icons.Default.Phone,
                contentDescription = null
            )
        },
        headlineContent = { Text(if (call.caller_id == Repository.profile.value?.id) "صادر: ${call.callee_id?.take(8)}" else "وارد: ${call.caller_id.take(8)}") },
        supportingContent = { Text("${modeLabel(call.mode)} · ${statusLabel(call.status)}") }
    )
}

private fun modeLabel(mode: String) = when (mode) {
    "video" -> "فيديو"
    "voice" -> "صوت"
    "group" -> "جماعي"
    else -> mode
}

private fun statusLabel(status: String) = when (status) {
    "ringing" -> "يرن…"
    "answered" -> "تمت الإجابة"
    "missed" -> "فائتة"
    "ended" -> "منتهية"
    else -> status
}

@Composable
private fun NewCallDialog(onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<UserDto>>(emptyList()) }
    var video by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اتصال جديد") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { q ->
                        query = q
                        Repository.searchUsers(q) { results = it }
                    },
                    label = { Text("ابحث بالاسم أو المعرّف") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = video, onCheckedChange = { video = it })
                    Text("مكالمة فيديو")
                }
                results.forEach { u ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                Repository.startCall(u.id, if (video) "video" else "voice") { onDismiss() }
                            }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(u.display_name)
                        Text("  @${u.handle}", color = Color.Gray)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}
