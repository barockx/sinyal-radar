package id.oktav.sinyalradar.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.oktav.sinyalradar.model.Device
import id.oktav.sinyalradar.model.SourceType

private val FILTERS = listOf("Semua", "Bernama", "Bluetooth", "Wi-Fi", "Jaringan", "Pelacak", "Perlu dicek")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    devices: List<Device>,
    now: Long,
    scanning: Boolean,
    lanProgress: Int?,
    lanMessage: String?,
    onTrack: (Device) -> Unit,
    onRescanLan: () -> Unit,
) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val trackers = devices.filter { it.isTracker }
    val following = trackers.filter { it.followAlert }

    val shown = remember(devices, filter) {
        devices
            .filter {
                when (filter) {
                    1 -> !it.name.isNullOrBlank()
                    2 -> it.type == SourceType.BLE || it.type == SourceType.BT_CLASSIC
                    3 -> it.type == SourceType.WIFI
                    4 -> it.type == SourceType.LAN
                    5 -> it.isTracker
                    6 -> it.suspicious || it.isTracker
                    else -> true
                }
            }
            .sortedWith(
                compareByDescending<Device> { it.followAlert }
                    .thenByDescending { it.isTracker }
                    .thenByDescending { it.rssi ?: -200 },
            )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FILTERS.forEachIndexed { i, label ->
                    val count = when (i) {
                        1 -> devices.count { !it.name.isNullOrBlank() }
                        5 -> trackers.size
                        6 -> devices.count { it.suspicious || it.isTracker }
                        else -> null
                    }
                    FilterChip(
                        selected = filter == i,
                        onClick = { filter = i },
                        label = { Text(if (count != null && count > 0) "$label ($count)" else label) },
                    )
                }
            }
        }

        if (following.isNotEmpty()) {
            item {
                NoticeCard(
                    "⚠ ${following.size} pelacak terus berada di dekat Anda (lebih dari 10 menit atau ikut berpindah " +
                        "tempat). Jika bukan milik Anda/keluarga, ketuk Lacak untuk mencarinya.",
                    TrackerRed,
                )
            }
        } else if (trackers.isNotEmpty()) {
            item {
                NoticeCard(
                    "${trackers.size} pelacak (AirTag/SmartTag/Tile) terdeteksi di sekitar. " +
                        "Biasanya milik orang di dekat Anda; aplikasi akan memperingatkan jika ada yang terus mengikuti.",
                    WarnOrange,
                )
            }
        }

        if (lanProgress != null) {
            item {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        "Memindai jaringan Wi-Fi lokal… $lanProgress%",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    LinearProgressIndicator(
                        progress = { lanProgress / 100f },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
        } else if (lanMessage != null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        lanMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRescanLan) { Text("Pindai ulang") }
                }
            }
        }

        if (shown.isEmpty()) {
            item {
                Text(
                    if (scanning) {
                        "Mencari sinyal… perangkat akan muncul di sini."
                    } else {
                        "Ketuk \"Mulai pindai\" untuk mencari perangkat elektronik yang memancarkan sinyal di sekitar Anda."
                    },
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            }
        }

        items(shown, key = { it.key }) { d ->
            DeviceCard(d, now, onTrack)
        }
    }
}
