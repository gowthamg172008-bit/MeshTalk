package com.meshtalk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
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
                            state.isHosting -> "Ready for another phone"
                            else -> "Starting local chat"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    if (connection == null) {
                        "Turn on this phone's hotspot to host, or join another phone's hotspot and connect by IP."
                    } else {
                        "Messages and photos stay on this local hotspot connection."
                    },
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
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
                Text("Host address on this phone", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Turn on your hotspot first. On the other phone, join it and enter one of these addresses.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                if (state.localAddresses.isEmpty()) {
                    Text("No local IP found yet. Turn on the hotspot, then refresh.", color = MaterialTheme.colorScheme.error)
                } else {
                    state.localAddresses.forEach { address ->
                        Text(address, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
                OutlinedButton(onClick = viewModel::refreshAddresses, modifier = Modifier.fillMaxWidth()) {
                    Text("Refresh address")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Join another phone", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = state.targetAddress,
                    onValueChange = viewModel::updateTargetAddress,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Host phone IP address") },
                    placeholder = { Text("e.g. 192.168.43.1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
                Button(onClick = viewModel::connect, modifier = Modifier.fillMaxWidth()) {
                    Text("Connect")
                }
            }
        }

        Text(
            "Both phones need MeshTalk installed. Keep the host phone's hotspot and app running while chatting.",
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
