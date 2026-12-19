package com.meshtalk

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MeshTalkTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    MeshTalkNavigation(
                        app = app,
                        openHotspotSettings = ::openHotspotSettings
                    )
                }
            }
        }
    }

    private fun openHotspotSettings() {
        val tetherSettings = Intent("android.settings.TETHER_SETTINGS")
        if (tetherSettings.resolveActivity(packageManager) != null) {
            startActivity(tetherSettings)
        } else {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}

@Composable
private fun MeshTalkNavigation(
    app: MeshTalkApplication,
    openHotspotSettings: () -> Unit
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
                onOpenChat = { peerId -> navController.navigate("chat/${android.net.Uri.encode(peerId)}") },
                onSettings = { navController.navigate("settings") },
                onHotspotSettings = openHotspotSettings
            )
        }
        composable(
            route = "chat/{peerId}",
            arguments = listOf(navArgument("peerId") { type = NavType.StringType })
        ) { entry ->
            val peerId = android.net.Uri.decode(entry.arguments?.getString("peerId").orEmpty())
            val chatViewModel: ChatViewModel = viewModel(
                key = "chat-$peerId",
                factory = ChatViewModelFactory(app, peerId)
            )
            ChatScreen(
                peerId = peerId,
                viewModel = chatViewModel,
                onBack = { navController.popBackStack() },
                onConnect = chatViewModel::reconnect
            )
        }
        composable("settings") {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
