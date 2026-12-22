package io.hflindroid.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.hflindroid.app.data.Strings
import io.hflindroid.app.data.VmConfig
import io.hflindroid.app.ui.screens.HomeScreen
import io.hflindroid.app.ui.screens.LayoutsScreen
import io.hflindroid.app.ui.screens.SettingsScreen
import io.hflindroid.app.ui.screens.StorageScreen
import io.hflindroid.app.ui.screens.VmEditorScreen
import io.hflindroid.app.ui.screens.VmSessionScreen
import io.hflindroid.app.ui.theme.HFLinDroidTheme
import io.hflindroid.app.ui.theme.LocalHfPalette

private enum class AppRoute {
    HUB, LAYOUTS, STORAGE, SETTINGS
}

class MainActivity : ComponentActivity() {
    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional */ }

    private val legacyStoragePermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { (application as HFLinDroidApp).repository.refreshStorageState() }

    override fun onResume() {
        super.onResume()
        (application as HFLinDroidApp).repository.refreshStorageState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Keep console hub clean & edge-to-edge
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            legacyStoragePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        val app = application as HFLinDroidApp
        setContent {
            val settings by app.repository.settings.collectAsState()
            HFLinDroidTheme(settings.themeId) {
                HFLinDroidRoot(app)
            }
        }
    }
}

@Composable
private fun HFLinDroidRoot(app: HFLinDroidApp) {
    val p = LocalHfPalette.current
    val settings by app.repository.settings.collectAsState()
    val s = Strings.of(settings.language)

    var route by remember { mutableStateOf(AppRoute.HUB) }
    var editingVm by remember { mutableStateOf<VmConfig?>(null) }
    var runningVm by remember { mutableStateOf<VmConfig?>(null) }

    // Fullscreen active VM session
    if (runningVm != null) {
        VmSessionScreen(
            vm = runningVm!!,
            repository = app.repository,
            session = app.sessionManager,
            onExit = { runningVm = null }
        )
        return
    }

    // Fullscreen Pro VM settings editor
    if (editingVm != null) {
        VmEditorScreen(
            initialVm = editingVm!!,
            repository = app.repository,
            runtime = app.runtime,
            onBack = { editingVm = null },
            onLaunch = { vm ->
                editingVm = null
                app.sessionManager.startVm(vm)
                runningVm = vm
            }
        )
        return
    }

    if (route == AppRoute.HUB) {
        HomeScreen(
            repository = app.repository,
            runtime = app.runtime,
            onLaunchVm = { vm ->
                app.sessionManager.startVm(vm)
                runningVm = vm
            },
            onOpenProEditor = { vm -> editingVm = vm },
            onOpenLayouts = { route = AppRoute.LAYOUTS },
            onOpenStorage = { route = AppRoute.STORAGE },
            onOpenSettings = { route = AppRoute.SETTINGS }
        )
        return
    }

    val title = when (route) {
        AppRoute.LAYOUTS -> s.navLayouts
        AppRoute.STORAGE -> s.navStorage
        AppRoute.SETTINGS -> s.navSettings
        AppRoute.HUB -> ""
    }

    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { route = AppRoute.HUB }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = p.textPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Text(title, color = p.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Box(modifier = Modifier.weight(1f)) {
            when (route) {
                AppRoute.LAYOUTS -> LayoutsScreen(repository = app.repository)
                AppRoute.STORAGE -> StorageScreen(repository = app.repository, runtime = app.runtime)
                AppRoute.SETTINGS -> SettingsScreen(repository = app.repository, runtime = app.runtime)
                AppRoute.HUB -> Unit
            }
        }
    }
}
