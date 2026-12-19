package com.meshtalk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
    onDiscover: () -> Unit,
    onOpenChat: (String) -> Unit,
    onSettings: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val connection by viewModel.connection.collectAsState()
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("MeshTalk", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Messages, nearby. No internet.", color = MaterialTheme.colorScheme.secondary)
            }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        when {
                            !state.bluetoothAvailable -> "Bluetooth unavailable"
                            !state.bluetoothEnabled -> "Bluetooth is turned off"
                            connection != null -> "Connected to ${connection?.deviceName}"
                            else -> "Not connected"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    if (connection == null) "Connect to a paired phone nearby to start chatting."
                    else "Your messages are sent directly over Bluetooth.",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                if (connection != null) {
                    Button(onClick = { onOpenChat(connection!!.deviceId) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Open chat")
                    }
                } else {
                    Button(
                        onClick = onDiscover,
                        enabled = state.bluetoothAvailable,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Connect Device")
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Available devices", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (state.devices.isNotEmpty()) {
                OutlinedButton(onClick = onDiscover) { Text("Refresh") }
            }
        }
        if (state.devices.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("No devices found", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Pair both phones in Android Bluetooth settings, then scan.", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                items(state.devices, key = { it.id }) { device ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.connect(device); onOpenChat(device.id) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(device.name, fontWeight = FontWeight.SemiBold)
                                Text(device.id, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                            }
                            Text("Connect", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        Text("My Device ID: ${android.provider.Settings.Secure.getString(androidx.compose.ui.platform.LocalContext.current.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "Unavailable"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f))
    }
    state.error?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissError,
            title = { Text("Bluetooth issue") },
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
        Icon(Icons.Default.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.height(58.dp))
        Spacer(Modifier.height(12.dp))
        Text("MeshTalk", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        CircularProgressIndicator()
    }
}
