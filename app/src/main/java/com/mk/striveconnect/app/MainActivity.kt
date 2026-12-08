package com.mk.striveconnect.app

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mk.striveconnect.core.permissions.BlePermissions
import com.mk.striveconnect.features.dashboard.DashboardScreen
import com.mk.striveconnect.features.gatt.GattScreen
import com.mk.striveconnect.features.misc.LogsScreen
import com.mk.striveconnect.features.misc.MoreScreen
import com.mk.striveconnect.features.health.HealthScreen
import com.mk.striveconnect.features.notifications.NotificationsScreen
import com.mk.striveconnect.features.watch.WatchFacesScreen
import com.mk.striveconnect.features.sync.SyncScreen
import com.mk.striveconnect.features.protocol.ProtocolScreen
import com.mk.striveconnect.features.scanner.ScannerScreen
import com.mk.striveconnect.navigation.Routes
import com.mk.striveconnect.ui.theme.StriveTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as StriveApp).container
        container.ensureService()
        setContent {
            val vm: MainViewModel = viewModel(factory = MainViewModel.Factory(container))
            val theme by vm.theme.collectAsStateWithLifecycle()
            StriveTheme(theme) { Root(vm) }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

@Composable
private fun Root(vm: MainViewModel) {
    val ctx = LocalContext.current
    val nav = rememberNavController()

    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val enableBt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (vm.scanner.isBluetoothEnabled()) pending?.invoke()
        else Toast.makeText(ctx, "Bluetooth is still off", Toast.LENGTH_SHORT).show()
        pending = null
    }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) {
            if (vm.scanner.isBluetoothEnabled()) { pending?.invoke(); pending = null }
            else enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } else {
            Toast.makeText(ctx, "Bluetooth permission denied - cannot scan or connect", Toast.LENGTH_LONG).show()
            pending = null
        }
    }
    val withBle: (() -> Unit) -> Unit = { action ->
        pending = action
        when {
            !BlePermissions.hasAll(ctx) -> perms.launch(BlePermissions.required())
            !vm.scanner.isBluetoothEnabled() -> enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> { action(); pending = null }
        }
    }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        if (BlePermissions.hasAll(ctx) && vm.scanner.isBluetoothEnabled()) vm.autoConnect()
    }
    LaunchedEffect(Unit) { vm.toast.collect { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() } }
    LaunchedEffect(Unit) {
        vm.exportReady.collect { uri ->
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(send, "Export diagnostic report"))
        }
    }

    val tabs = listOf(
        Tab(Routes.DASHBOARD, "Home", Icons.Default.Home),
        Tab(Routes.SCANNER, "Scan", Icons.Default.Search),
        Tab(Routes.WATCH, "Watch", Icons.Default.Face),
        Tab(Routes.HEALTH, "Health", Icons.Default.Favorite),
        Tab(Routes.MORE, "More", Icons.Default.MoreVert),
    )
    val subRoutes = setOf(Routes.CONTROLS, Routes.SYNC, Routes.GATT, Routes.PROTOCOL, Routes.NOTIFICATIONS, Routes.LOGS)
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    val selectedTab = when { current == Routes.COMPOSER -> Routes.WATCH; current in subRoutes -> Routes.MORE; else -> current }

    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEach { t ->
                NavigationBarItem(
                    selected = selectedTab == t.route,
                    onClick = { navTo(nav, t.route) },
                    icon = { Icon(t.icon, contentDescription = t.label) },
                    label = { Text(t.label) },
                )
            }
        }
    }) { pad ->
        NavHost(nav, startDestination = Routes.DASHBOARD, modifier = Modifier.padding(pad)) {
            composable(Routes.DASHBOARD) { DashboardScreen(vm, withBle) { navTo(nav, it) } }
            composable(Routes.SCANNER) { ScannerScreen(vm, withBle) { navTo(nav, Routes.GATT) } }
            composable(Routes.WATCH) { WatchFacesScreen(vm) { navTo(nav, Routes.COMPOSER) } }
            composable(Routes.CONTROLS) { com.mk.striveconnect.features.controls.ControlsScreen(vm) }
            composable(Routes.COMPOSER) { com.mk.striveconnect.features.watch.ComposerScreen(vm) }
            composable(Routes.HEALTH) { HealthScreen(vm) }
            composable(Routes.MORE) { MoreScreen(vm) { navTo(nav, it) } }
            composable(Routes.SYNC) { SyncScreen(vm) }
            composable(Routes.GATT) { GattScreen(vm, withBle) }
            composable(Routes.PROTOCOL) { ProtocolScreen(vm) }
            composable(Routes.NOTIFICATIONS) { NotificationsScreen(vm) }
            composable(Routes.LOGS) { LogsScreen(vm) }
        }
    }
}

private fun navTo(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo(Routes.DASHBOARD)
        launchSingleTop = true
    }
}
