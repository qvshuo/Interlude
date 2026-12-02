package art.anjing.interlude

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import art.anjing.interlude.data.AppEntry
import art.anjing.interlude.ui.HomeActions
import art.anjing.interlude.ui.HomeScreen

class MainActivity : ComponentActivity() {
    private lateinit var model: HomeViewModel
    private var feedback: Toast? = null
    private var networkStatus by mutableStateOf(NetworkStatus.Offline)
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_PACKAGE_REMOVED && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            model.refresh(forceRefresh = true)
        }
    }
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            networkStatus = NetworkStatus.Offline
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            networkStatus = caps.toNetworkStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[HomeViewModel::class.java]
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val actions = remember {
                HomeActions(
                    onFocus = model::onFocusChanged,
                    onFocusRequestHandled = model::onFocusRequestHandled,
                    onInputs = { launch(Intent("com.android.tv.action.VIEW_INPUTS")) },
                    onNetwork = { if (!launch(Intent(Settings.ACTION_WIFI_SETTINGS))) launch(Intent(Settings.ACTION_SETTINGS)) },
                    onSettings = { launch(Intent(Settings.ACTION_SETTINGS)) },
                    onHidden = { id, hidden -> model.setHidden(id, hidden)?.let(::showFeedback) },
                    onToggleHidden = { model.toggleHiddenApps()?.let(::showFeedback) },
                    onOpen = { app -> if (openApp(app)) model.recordLaunch(app.id) else model.refresh(forceRefresh = true) },
                )
            }
            HomeScreen(state, networkStatus, actions)
        }
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }, RECEIVER_NOT_EXPORTED)
        val connectivity = getSystemService(ConnectivityManager::class.java)
        networkStatus = connectivity.getNetworkCapabilities(connectivity.activeNetwork).toNetworkStatus()
        connectivity.registerDefaultNetworkCallback(networkCallback, Handler(mainLooper))
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) model.onHome()
    }

    override fun onStop() {
        unregisterReceiver(packageReceiver)
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkCallback)
        super.onStop()
    }

    private fun openApp(app: AppEntry): Boolean = launch(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    )

    private fun launch(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) { false }
    catch (_: SecurityException) { false }

    private fun showFeedback(message: String) {
        feedback?.cancel()
        feedback = Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).also { it.show() }
    }
}

private fun NetworkCapabilities?.toNetworkStatus(): NetworkStatus = when {
    this == null -> NetworkStatus.Offline
    hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkStatus.Ethernet
    else -> NetworkStatus.Wifi
}
