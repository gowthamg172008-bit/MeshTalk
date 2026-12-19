package com.meshtalk

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.meshtalk.ui.ChatScreen
import com.meshtalk.ui.HomeScreen
import com.meshtalk.ui.MeshTalkTheme
import com.meshtalk.ui.SettingsScreen
import com.meshtalk.ui.SplashScreen
import com.meshtalk.viewmodel.ChatViewModel
import com.meshtalk.viewmodel.ChatViewModelFactory
import com.meshtalk.viewmodel.HomeViewModel
import com.meshtalk.viewmodel.HomeViewModelFactory
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val app get() = application as MeshTalkApplication
    private lateinit var permissionLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var bluetoothEnableLauncher: ActivityResultLauncher<Intent>
    private var pendingPermissionResult: ((Boolean) -> Unit)? = null
    private var pendingBluetoothEnabled: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            pendingPermissionResult?.invoke(result.values.all { it })
        }
        bluetoothEnableLauncher = registerForActivityResult(StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) pendingBluetoothEnabled?.invoke()
        }
        setContent {
            MeshTalkTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    MeshTalkNavigation(
                        app = app,
                        requestBluetoothPermissions = ::requestBluetoothPermissions,
                        requestBluetoothEnable = ::requestBluetoothEnable
                    )
                }
            }
        }
    }

    private fun requestBluetoothPermissions(onGranted: (Boolean) -> Unit) {
        val permissions = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        pendingPermissionResult = onGranted
        permissionLauncher.launch(permissions)
    }

    private fun requestBluetoothEnable(onEnabled: () -> Unit) {
        pendingBluetoothEnabled = onEnabled
        bluetoothEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }
}

@Composable
private fun MeshTalkNavigation(
    app: MeshTalkApplication,
    requestBluetoothPermissions: ((Boolean) -> Unit) -> Unit,
    requestBluetoothEnable: (() -> Unit) -> Unit
) {
    val navController = rememberNavController()
    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(850)
        showSplash = false
    }
    if (showSplash) {
        SplashScreen()
        return
    }

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModelFactory(app))
            HomeScreen(
                viewModel = homeViewModel,
                onDiscover = {
                    requestBluetoothPermissions { granted ->
                        if (!granted) {
                            homeViewModel.permissionDenied()
                        } else if (homeViewModel.refreshBluetoothEnabled()) {
                            homeViewModel.discover()
                        } else {
                            requestBluetoothEnable(homeViewModel::discover)
                        }
                    }
                },
                onOpenChat = { peerId ->
                    navController.navigate("chat/${Uri.encode(peerId)}")
                },
                onSettings = { navController.navigate("settings") }
            )
        }
        composable(
            route = "chat/{peerId}",
            arguments = listOf(navArgument("peerId") { type = NavType.StringType })
        ) { entry ->
            val peerId = Uri.decode(entry.arguments?.getString("peerId").orEmpty())
            val chatViewModel: ChatViewModel = viewModel(
                key = "chat-$peerId",
                factory = ChatViewModelFactory(app, peerId)
            )
            ChatScreen(
                peerId = peerId,
                viewModel = chatViewModel,
                onBack = { navController.popBackStack() },
                onConnect = {
                    requestBluetoothPermissions {
                        if (it) {
                            if (app.bluetoothRepository.isBluetoothEnabled()) {
                                chatViewModel.reconnect()
                            } else {
                                requestBluetoothEnable(chatViewModel::reconnect)
                            }
                        } else {
                            chatViewModel.reportError("Bluetooth permission is required to reconnect.")
                        }
                    }
                }
            )
        }
        composable("settings") {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
