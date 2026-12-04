package id.oktav.sinyalradar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.oktav.sinyalradar.model.Device
import id.oktav.sinyalradar.model.SourceType
import id.oktav.sinyalradar.model.kind
import java.util.Locale
import kotlin.math.roundToInt

val Accent = Color(0xFF4FC3F7)
val TrackerRed = Color(0xFFFF5252)
val WarnOrange = Color(0xFFFFB74D)

private val AppColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00222E),
    secondary = Color(0xFF80CBC4),
    background = Color(0xFF0B1220),
    surface = Color(0xFF111A2E),
    surfaceVariant = Color(0xFF1A2540),
    error = TrackerRed,
)

@Composable
fun SinyalTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, content = content)
}

fun typeColor(d: Device): Color = when {
    d.isTracker -> TrackerRed
    d.suspicious -> WarnOrange
    d.type == SourceType.BLE -> Accent
    d.type == SourceType.BT_CLASSIC -> Color(0xFF7986CB)
    d.type == SourceType.WIFI -> Color(0xFF81C784)
    else -> Color(0xFFBA68C8)
}

fun typeEmoji(d: Device): String = d.kind.emoji

/** 0 = sangat lemah (±-100 dBm), 1 = sangat kuat (±-35 dBm). */
fun strength(rssi: Int?): Float =
    if (rssi == null) 0f else ((rssi + 100) / 65f).coerceIn(0f, 1f)

fun formatDistance(m: Double?): String = when {
    m == null -> "-"
    m < 1.0 -> "< 1 m"
    m < 10.0 -> String.format(Locale("id", "ID"), "± %.1f m", m)
    else -> "± ${m.roundToInt()} m"
}

fun ago(now: Long, t: Long): String {
    val s = ((now - t) / 1000).coerceAtLeast(0)
    return when {
        s < 2 -> "baru saja"
        s < 60 -> "$s dtk lalu"
        s < 3600 -> "${s / 60} mnt lalu"
        else -> "${s / 3600} jam lalu"
    }
}

@Composable
fun SignalBars(level: Float, color: Color) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(6, 10, 14, 18).forEachIndexed { i, h ->
            val on = level > i / 4f
            Box(
                Modifier
                    .width(4.dp)
                    .height(h.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (on) color else Color.White.copy(alpha = 0.15f)),
            )
        }
    }
}

@Composable
fun DeviceCard(d: Device, now: Long, onTrack: ((Device) -> Unit)?) {
    val color = typeColor(d)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { Text(typeEmoji(d), fontSize = 18.sp) }

            Spacer(Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                val name = d.name?.takeIf { it.isNotBlank() }
                Text(
                    name ?: (d.trackerType ?: d.category),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (name != null) {
                    Text(d.category, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    d.nameSource?.let {
                        Text("👤 Nama dari: $it", style = MaterialTheme.typography.labelSmall, color = muted)
                    }
                } else {
                    Text(
                        "Nama tidak disiarkan",
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        fontStyle = FontStyle.Italic,
                    )
                }
                Text(
                    listOfNotNull(d.type.label, d.address, d.vendor).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                d.details?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 2)
                }
                if (d.followAlert) {
                    Text(
                        "⚠ Terus berada di dekat Anda",
                        style = MaterialTheme.typography.labelSmall,
                        color = TrackerRed,
                        fontWeight = FontWeight.Bold,
                    )
                } else if (d.suspicious && !d.isTracker) {
                    Text("⚠ Perlu dicek", style = MaterialTheme.typography.labelSmall, color = WarnOrange)
                }
            }

            Spacer(Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                if (d.rssi != null) {
                    SignalBars(strength(d.rssi), color)
                    Text("${d.rssi} dBm", style = MaterialTheme.typography.labelSmall)
                    Text(formatDistance(d.estimatedDistanceM()), style = MaterialTheme.typography.labelSmall, color = muted)
                }
                Text(ago(now, d.lastSeen), style = MaterialTheme.typography.labelSmall, color = muted)
                if (onTrack != null && d.type != SourceType.LAN) {
                    TextButton(
                        onClick = { onTrack(d) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp),
                    ) { Text("Lacak") }
                }
            }
        }
    }
}

@Composable
fun NoticeCard(text: String, color: Color, action: String? = null, onAction: (() -> Unit)? = null) {
    Card(
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.15f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            if (action != null && onAction != null) {
                TextButton(onClick = onAction) { Text(action, color = color) }
            }
        }
    }
}
