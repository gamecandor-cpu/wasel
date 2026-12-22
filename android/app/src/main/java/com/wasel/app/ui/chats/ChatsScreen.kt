package com.wasel.app.ui.chats

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.wasel.app.model.UserDto

@Composable
fun ChatsScreen(onOpenConversation: (String) -> Unit) {
    val items by Repository.conversations.collectAsState()
    var showNew by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showNew = true }) {
                Icon(Icons.Default.Add, contentDescription = "محادثة جديدة")
            }
        }
    ) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("لا توجد محادثات بعد — اضغط + لبدء محادثة")
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
            ) {
                items(items) { c ->
                    ListItem(
                        leadingContent = { Icon(Icons.Default.Person, contentDescription = null) },
                        headlineContent = { Text(c.title ?: "محادثة ${c.id.take(6)}") },
                        supportingContent = { Text(c.last_message ?: "ابدأ المحادثة") },
                        modifier = Modifier.clickable { onOpenConversation(c.id) }
                    )
                }
            }
        }
    }

    if (showNew) {
        NewChatDialog(
            onDismiss = { showNew = false },
            onOpened = { id -> showNew = false; onOpenConversation(id) }
        )
    }
}

@Composable
private fun NewChatDialog(onDismiss: () -> Unit, onOpened: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<UserDto>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("محادثة جديدة") },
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
                results.forEach { u ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                val me = Repository.profile.value?.id ?: return@clickable
                                Repository.createConversation(u.display_name, listOf(me, u.id)) { id ->
                                    if (id != null) onOpened(id)
                                }
                            }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(u.display_name)
                        Spacer(Modifier.height(0.dp))
                        Text("  @${u.handle}", color = Color.Gray)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(convId: String, onBack: () -> Unit) {
    val all by Repository.messages.collectAsState()
    val list = all[convId].orEmpty()
    val meId = Repository.profile.value?.id
    var draft by remember { mutableStateOf("") }

    androidx.compose.runtime.LaunchedEffect(convId) { Repository.openConversation(convId) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "رجوع")
                    }
                },
                title = { Text("محادثة") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(list) { m -> MessageBubble(m.body, mine = m.sender_id == meId) }
            }
            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("اكتب رسالة…") },
                    maxLines = 4
                )
                IconButton(onClick = {
                    val text = draft.trim()
                    if (text.isNotBlank()) {
                        Repository.sendMessage(convId, text, null)
                        draft = ""
                    }
                }) {
                    Icon(Icons.Default.Send, contentDescription = "إرسال")
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(text: String, mine: Boolean) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = if (mine) Color(0xFF0084FF) else Color(0xFFE8ECF2),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.padding(vertical = 2.dp)
        ) {
            Text(
                text,
                color = if (mine) Color.White else Color.Black,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}
