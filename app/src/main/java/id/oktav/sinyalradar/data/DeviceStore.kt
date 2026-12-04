package id.oktav.sinyalradar.data

import android.location.Location
import id.oktav.sinyalradar.model.Device
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** Penyimpanan semua perangkat yang terdeteksi selama aplikasi berjalan (hanya di memori). */
object DeviceStore {
    /** Pelacak dianggap "mengikuti" jika terlihat di dua titik yang berjarak sejauh ini. */
    private const val FOLLOW_DISTANCE_M = 200f

    /** ...atau terus terdeteksi di dekat pengguna selama ini. */
    private const val FOLLOW_TIME_MS = 10 * 60 * 1000L

    private val _devices = MutableStateFlow<Map<String, Device>>(emptyMap())
    val devices: StateFlow<Map<String, Device>> = _devices.asStateFlow()

    private val firstLocation = ConcurrentHashMap<String, Location>()

    /** Sumber nama yang lebih dapat dipercaya menang atas sumber yang lebih lemah. */
    private fun namePriority(source: String?): Int = when (source) {
        "Dipasangkan" -> 6
        "mDNS", "UPnP" -> 5
        "NetBIOS" -> 4
        "Siaran Bluetooth", "Bluetooth", "SSID Wi-Fi" -> 3
        "DNS lokal" -> 2
        null -> 0
        else -> 1
    }

    /** Memperbarui nama perangkat yang sudah ada (tanpa mengubah sinyal/waktu terlihat). */
    fun rename(key: String, name: String, source: String) {
        if (name.isBlank()) return
        _devices.update { map ->
            val old = map[key] ?: return@update map
            if (old.name != null && namePriority(source) < namePriority(old.nameSource)) return@update map
            if (old.name == name && old.nameSource == source) return@update map
            map + (key to old.copy(name = name, nameSource = source))
        }
    }

    fun upsert(incoming: Device, location: Location? = null) {
        var movedWithUser = false
        if (incoming.isTracker && location != null) {
            val first = firstLocation.putIfAbsent(incoming.key, location)
            if (first != null && first.distanceTo(location) >= FOLLOW_DISTANCE_M) movedWithUser = true
        }

        _devices.update { map ->
            val old = map[incoming.key]
            val merged = if (old == null) {
                incoming.copy(followAlert = movedWithUser)
            } else {
                val raw = incoming.rawRssi
                val oldRssi = old.rssi
                val smooth: Int? = when {
                    raw == null -> oldRssi
                    oldRssi == null -> raw
                    else -> (oldRssi * 0.6 + raw * 0.4).roundToInt()
                }
                val longPresence = incoming.isTracker &&
                    (incoming.lastSeen - old.firstSeen) >= FOLLOW_TIME_MS
                val useNewName = incoming.name != null &&
                    (old.name == null || namePriority(incoming.nameSource) >= namePriority(old.nameSource))
                incoming.copy(
                    name = if (useNewName) incoming.name else old.name,
                    nameSource = if (useNewName) incoming.nameSource else old.nameSource,
                    rssi = smooth,
                    firstSeen = old.firstSeen,
                    seenCount = old.seenCount + 1,
                    vendor = incoming.vendor ?: old.vendor,
                    trackerType = incoming.trackerType ?: old.trackerType,
                    details = incoming.details ?: old.details,
                    suspicious = old.suspicious || incoming.suspicious,
                    followAlert = old.followAlert || movedWithUser || longPresence,
                )
            }
            map + (incoming.key to merged)
        }
    }

    fun clear() {
        _devices.value = emptyMap()
        firstLocation.clear()
    }
}
