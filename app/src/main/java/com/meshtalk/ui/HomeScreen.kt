package com.meshtalk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meshtalk.viewmodel.HomeViewModel

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenChat: (String) -> Unit,
    onSettings: () -> Unit,
    onHotspotSettings: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val connection by viewModel.connection.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("MeshTalk", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Phone-to-phone over hotspot. No internet.", color = MaterialTheme.colorScheme.secondary)
            }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        when {
                            connection != null -> "Connected to ${connection?.deviceName}"
                            state.groupKeyword != null -> "Group '${state.groupKeyword}' is ready"
                            state.isHosting -> "Create or join a group"
                            else -> "Starting local chat"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    if (connection == null && state.groupKeyword == null) {
                        "Create a group on the hotspot phone, or join an existing group with its keyword."
                    } else {
                        "Everyone must be connected to the same phone hotspot. Messages and photos stay on this local network."
                    },
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                if (state.groupKeyword != null) {
                    Text(
                        "Group keyword: ${state.groupKeyword}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (connection != null) {
                    Button(
                        onClick = { onOpenChat(connection!!.deviceId) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open chat")
                    }
                } else {
                    OutlinedButton(onClick = onHotspotSettings, modifier = Modifier.fillMaxWidth()) {
                        Text("Open hotspot settings")
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Create a group", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Turn on this phone's hotspot. Choose a 3-32 character keyword and share it with everyone who should join.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                OutlinedTextField(
                    value = state.hostKeyword,
                    onValueChange = viewModel::updateHostKeyword,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Create a group keyword") },
                    placeholder = { Text("e.g. family-chat") },
                    singleLine = true
                )
                Button(
                    onClick = viewModel::createGroup,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.hostKeyword.isNotBlank()
                ) {
                    Text("Create group")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Join a group", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Join the same hotspot Wi-Fi, then enter the host's keyword. It is not case-sensitive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                OutlinedTextField(
                    value = state.joinKeyword,
                    onValueChange = viewModel::updateJoinKeyword,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Group keyword") },
                    placeholder = { Text("e.g. family-chat") },
                    singleLine = true
                )
                Button(
                    onClick = viewModel::joinGroup,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.joinKeyword.isNotBlank() && !state.isSearching
                ) {
                    if (state.isSearching) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Find and join")
                    }
                }
            }
        }

        if (state.participants.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Phones in this group", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    state.participants.forEach { participant ->
                        Text(participant.name, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                    }
                }
            }
        }

        Text(
            "All phones need MeshTalk installed and connected to the same hotspot. Keep the host phone and app running while chatting.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
        )
        Spacer(Modifier.height(6.dp))
    }

    state.error?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Connection issue") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = viewModel::dismissError) { Text("OK") } }
        )
    }
}

@Composable
fun SplashScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.height(58.dp))
        Spacer(Modifier.height(12.dp))
        Text("MeshTalk", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        CircularProgressIndicator()
    }
}
