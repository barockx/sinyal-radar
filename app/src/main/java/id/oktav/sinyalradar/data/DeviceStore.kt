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
                incoming.copy(
                    name = incoming.name ?: old.name,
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
