package com.wasel.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wasel.app.data.Repository
import com.wasel.app.ui.calls.CallsScreen
import com.wasel.app.ui.chats.ChatsScreen
import com.wasel.app.ui.chats.ConversationScreen
import com.wasel.app.ui.room.RoomScreen
import com.wasel.app.ui.settings.SettingsScreen
import com.wasel.app.ui.setup.SetupScreen

@Composable
fun WaselApp() {
    val profile by Repository.profile.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var openConvId by remember { mutableStateOf<String?>(null) }

    if (profile == null) {
        SetupScreen()
        return
    }

    openConvId?.let { convId ->
        ConversationScreen(convId = convId, onBack = { openConvId = null })
        return
    }

    val tabs = listOf("الدردشات", "المكالمات", "الغرفة", "الإعدادات")
    Scaffold(
        topBar = { WaselTopBar() },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        label = { Text(label) },
                        icon = { Text(label.first().toString()) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            when (selectedTab) {
                0 -> ChatsScreen(onOpenConversation = { openConvId = it })
                1 -> CallsScreen()
                2 -> RoomScreen()
                else -> SettingsScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WaselTopBar() {
    TopAppBar(title = { Text("واصل", fontWeight = FontWeight.Bold) })
}
