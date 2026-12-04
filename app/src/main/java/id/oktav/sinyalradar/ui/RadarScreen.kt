package id.oktav.sinyalradar.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.oktav.sinyalradar.model.Device
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

private val RINGS = listOf(1.0, 3.0, 10.0, 30.0)

/** Jarak (meter) → posisi dari pusat radar (0..1), skala logaritmik. */
private fun radiusFraction(m: Double): Float =
    (ln(1 + m) / ln(1 + 50.0)).toFloat().coerceIn(0.06f, 1f)

@Composable
fun RadarScreen(
    devices: List<Device>,
    now: Long,
    scanning: Boolean,
    onTrack: (Device) -> Unit,
) {
    val recent = remember(devices, now) {
        devices.filter { it.rssi != null && now - it.lastSeen < 20_000 }
    }
    val transition = rememberInfiniteTransition(label = "sweep")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart),
        label = "sweepAngle",
    )
    val lineColor = MaterialTheme.colorScheme.primary

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val maxR = size.minDimension / 2f * 0.95f

                drawCircle(lineColor.copy(alpha = 0.05f), radius = maxR, center = c)
                RINGS.forEach { m ->
                    drawCircle(
                        lineColor.copy(alpha = 0.3f),
                        radius = maxR * radiusFraction(m),
                        center = c,
                        style = Stroke(1.dp.toPx()),
                    )
                }
                drawLine(lineColor.copy(alpha = 0.12f), Offset(c.x - maxR, c.y), Offset(c.x + maxR, c.y))
                drawLine(lineColor.copy(alpha = 0.12f), Offset(c.x, c.y - maxR), Offset(c.x, c.y + maxR))

                if (scanning) {
                    drawArc(
                        color = lineColor.copy(alpha = 0.15f),
                        startAngle = sweep - 35f,
                        sweepAngle = 35f,
                        useCenter = true,
                        topLeft = Offset(c.x - maxR, c.y - maxR),
                        size = Size(maxR * 2, maxR * 2),
                    )
                    val rad = Math.toRadians(sweep.toDouble())
                    drawLine(
                        lineColor.copy(alpha = 0.7f),
                        c,
                        Offset(c.x + (cos(rad) * maxR).toFloat(), c.y + (sin(rad) * maxR).toFloat()),
                        strokeWidth = 2.dp.toPx(),
                    )
                }

                recent.forEach { d ->
                    val dist = d.estimatedDistanceM() ?: return@forEach
                    val r = maxR * radiusFraction(dist)
                    val angle = Math.toRadians(((d.key.hashCode() and 0x7fffffff) % 360).toDouble())
                    val p = Offset(c.x + (cos(angle) * r).toFloat(), c.y + (sin(angle) * r).toFloat())
                    val col = typeColor(d)
                    val big = d.isTracker || d.suspicious
                    drawCircle(col.copy(alpha = 0.25f), radius = (if (big) 13 else 9).dp.toPx(), center = p)
                    drawCircle(col, radius = (if (big) 6 else 4).dp.toPx(), center = p)
                }
                drawCircle(lineColor, radius = 5.dp.toPx(), center = c)
            }
        }

        Text(
            "Lingkaran: 1 m · 3 m · 10 m · 30 m dari Anda (pusat). " +
                "Jarak hanya perkiraan dari kuat sinyal; arah titik bukan arah sebenarnya karena HP tidak bisa membaca arah sinyal.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Legend(Accent, "BLE")
            Legend(Color(0xFF7986CB), "Bluetooth")
            Legend(Color(0xFF81C784), "Wi-Fi")
            Legend(WarnOrange, "Perlu dicek")
            Legend(TrackerRed, "Pelacak")
        }

        Text(
            "Terdekat (${recent.size} aktif)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            recent.sortedByDescending { it.rssi ?: -200 }.take(8).forEach { d ->
                DeviceCard(d, now, onTrack)
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
