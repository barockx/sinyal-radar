package id.oktav.sinyalradar.model

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

enum class SourceType(val label: String) {
    BLE("Bluetooth LE"),
    BT_CLASSIC("Bluetooth"),
    WIFI("Wi-Fi"),
    LAN("Jaringan lokal"),
}

data class Device(
    val key: String,
    val type: SourceType,
    val name: String?,
    val address: String,
    /** Kekuatan sinyal yang sudah dihaluskan (dBm). Null untuk perangkat LAN. */
    val rssi: Int?,
    /** Kekuatan sinyal mentah dari pembacaan terakhir (dBm). */
    val rawRssi: Int?,
    val category: String,
    val frequencyMhz: Int? = null,
    val vendor: String? = null,
    val trackerType: String? = null,
    val details: String? = null,
    val firstSeen: Long,
    val lastSeen: Long,
    val seenCount: Int = 1,
    /** Perlu dicek: kemungkinan kamera, pelacak, atau modul tersembunyi. */
    val suspicious: Boolean = false,
    /** Pelacak yang terus berada di dekat pengguna (lama atau berpindah lokasi). */
    val followAlert: Boolean = false,
    /** Dari mana nama perangkat didapat (Siaran Bluetooth, Dipasangkan, mDNS, NetBIOS, UPnP, DNS lokal, SSID). */
    val nameSource: String? = null,
) {
    val isTracker: Boolean get() = trackerType != null

    val displayName: String
        get() = name?.takeIf { it.isNotBlank() } ?: trackerType ?: category

    /** Perkiraan jarak kasar dalam meter dari kekuatan sinyal. */
    fun estimatedDistanceM(): Double? {
        val r = rssi ?: return null
        return when (type) {
            SourceType.WIFI -> {
                val f = (frequencyMhz ?: 2437).toDouble()
                10.0.pow((27.55 - 20 * log10(f) + abs(r)) / 20.0)
            }
            SourceType.BLE, SourceType.BT_CLASSIC -> 10.0.pow((-59.0 - r) / (10 * 2.5))
            SourceType.LAN -> null
        }
    }
}
