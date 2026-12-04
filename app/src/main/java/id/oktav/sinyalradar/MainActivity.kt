package id.oktav.sinyalradar

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.oktav.sinyalradar.ui.DeviceListScreen
import id.oktav.sinyalradar.ui.NoticeCard
import id.oktav.sinyalradar.ui.Permissions
import id.oktav.sinyalradar.ui.Radar3DScreen
import id.oktav.sinyalradar.ui.RadarWebView
import id.oktav.sinyalradar.ui.ScanViewModel
import id.oktav.sinyalradar.ui.SinyalTheme
import id.oktav.sinyalradar.ui.SystemStatus
import id.oktav.sinyalradar.ui.TrackerRed
import id.oktav.sinyalradar.ui.TrackerScreen
import id.oktav.sinyalradar.ui.WarnOrange

class MainActivity : ComponentActivity() {

    private val vm: ScanViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            vm.refreshStatus()
            if (Permissions.allGranted(this) && !vm.scanning.value) vm.start()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SinyalTheme {
                SinyalRadarApp(vm) { permissionLauncher.launch(Permissions.required()) }
            }
        }
        if (!Permissions.allGranted(this)) {
            permissionLauncher.launch(Permissions.required())
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshStatus()
    }
}

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("Daftar", Icons.Default.Search),
    Tab("Radar", Icons.Default.Place),
    Tab("Pelacak", Icons.Default.LocationOn),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SinyalRadarApp(vm: ScanViewModel, requestPermissions: () -> Unit) {
    val deviceMap by vm.devices.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val trackedKey by vm.trackedKey.collectAsStateWithLifecycle()
    val history by vm.trackHistory.collectAsStateWithLifecycle()
    val lanProgress by vm.lanProgress.collectAsStateWithLifecycle()
    val lanMessage by vm.lanMessage.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    val devices = remember(deviceMap) { deviceMap.values.toList() }
    val tracked = trackedKey?.let { deviceMap[it] }

    // Radar 3D dibuat sekali dan dipakai ulang saat berpindah tab.
    val context = LocalContext.current
    val radarView = remember { RadarWebView(context) }
    DisposableEffect(radarView) { onDispose { radarView.destroy() } }

    val onTrack: (id.oktav.sinyalradar.model.Device) -> Unit = {
        vm.track(it.key)
        tab = 2
    }
    val onToggle: () -> Unit = {
        if (!status.permissionsOk) requestPermissions() else vm.toggle()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text("Sinyal Radar", fontWeight = FontWeight.Bold)
                        Text(
                            if (scanning) "Memindai… ${devices.size} perangkat" else "${devices.size} perangkat · berhenti",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { vm.clear() }) {
                        Icon(Icons.Default.Delete, contentDescription = "Bersihkan daftar")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                TABS.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab != 2) {
                ExtendedFloatingActionButton(
                    onClick = onToggle,
                    icon = { Icon(if (scanning) Icons.Default.Close else Icons.Default.PlayArrow, contentDescription = null) },
                    text = { Text(if (scanning) "Berhenti" else "Mulai pindai") },
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            StatusNotices(status, requestPermissions)
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> DeviceListScreen(
                        devices = devices,
                        now = now,
                        scanning = scanning,
                        lanProgress = lanProgress,
                        lanMessage = lanMessage,
                        onTrack = onTrack,
                        onRescanLan = { vm.startLan() },
                    )
                    1 -> Radar3DScreen(radarView, devices, now, scanning) { key ->
                        vm.track(key)
                        tab = 2
                    }
                    else -> TrackerScreen(
                        device = tracked,
                        history = history,
                        now = now,
                        scanning = scanning,
                        onStartScan = onToggle,
                        onStopTracking = {
                            vm.stopTracking()
                            tab = 0
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusNotices(status: SystemStatus, requestPermissions: () -> Unit) {
    val context = LocalContext.current
    fun open(action: String) {
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!status.permissionsOk) {
            NoticeCard(
                "Izin Bluetooth, lokasi, dan perangkat sekitar diperlukan untuk memindai sinyal.",
                TrackerRed, "Beri izin", requestPermissions,
            )
        }
        if (status.noBluetooth) {
            NoticeCard("HP ini tidak memiliki Bluetooth.", WarnOrange)
        } else if (status.bluetoothOff) {
            NoticeCard("Bluetooth mati — pelacak, earphone, dan jam pintar tidak akan terdeteksi.", WarnOrange, "Nyalakan") {
                open(Settings.ACTION_BLUETOOTH_SETTINGS)
            }
        }
        if (status.locationOff) {
            NoticeCard("Layanan lokasi mati — Android mewajibkannya untuk pemindaian Wi-Fi dan Bluetooth.", WarnOrange, "Buka") {
                open(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            }
        }
        if (status.wifiOff) {
            NoticeCard("Wi-Fi mati — pemindaian Wi-Fi dan jaringan lokal terbatas.", WarnOrange, "Buka") {
                open(Settings.ACTION_WIFI_SETTINGS)
            }
        }
    }
}
