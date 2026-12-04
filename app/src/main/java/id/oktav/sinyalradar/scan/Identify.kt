package id.oktav.sinyalradar.scan

import android.bluetooth.BluetoothClass
import android.bluetooth.le.ScanRecord
import android.os.ParcelUuid

/** Aturan sederhana untuk menebak jenis perangkat dari sinyal yang dipancarkannya. */
object Identify {

    private fun uuid16(hex: String): ParcelUuid =
        ParcelUuid.fromString("0000$hex-0000-1000-8000-00805F9B34FB")

    private val SAMSUNG_TAG = uuid16("FD5A")
    private val TILE_A = uuid16("FEED")
    private val TILE_B = uuid16("FEEC")
    private val EDDYSTONE = uuid16("FEAA")

    // ---------- Pelacak (AirTag, SmartTag, Tile, Google Find Hub) ----------

    fun tracker(record: ScanRecord?): String? {
        if (record == null) return null

        val apple = record.getManufacturerSpecificData(0x004C)
        if (apple != null && apple.isNotEmpty() && (apple[0].toInt() and 0xFF) == 0x12) {
            return "Pelacak Apple Find My (AirTag/sejenis)"
        }

        val uuids: List<ParcelUuid> = record.serviceUuids ?: emptyList()
        val serviceData: Map<ParcelUuid, ByteArray> = record.serviceData ?: emptyMap()

        if (SAMSUNG_TAG in uuids || serviceData.containsKey(SAMSUNG_TAG)) {
            return "Samsung Galaxy SmartTag"
        }
        if (TILE_A in uuids || TILE_B in uuids ||
            serviceData.containsKey(TILE_A) || serviceData.containsKey(TILE_B)
        ) {
            return "Pelacak Tile"
        }
        val eddy = serviceData[EDDYSTONE]
        if (eddy != null && eddy.isNotEmpty()) {
            val frame = eddy[0].toInt() and 0xFF
            if (frame == 0x40 || frame == 0x41) return "Pelacak Google Find Hub"
        }
        return null
    }

    // ---------- Bluetooth LE ----------

    fun bleCategory(record: ScanRecord?, name: String?): String {
        val apple = record?.getManufacturerSpecificData(0x004C)
        if (apple != null && apple.isNotEmpty()) {
            return when (apple[0].toInt() and 0xFF) {
                0x07 -> "AirPods / Beats"
                0x10 -> "Perangkat Apple (iPhone/iPad/Mac)"
                0x09 -> "Apple TV / AirPlay"
                0x02 -> "Beacon (iBeacon)"
                else -> "Perangkat Apple"
            }
        }
        if (record?.getManufacturerSpecificData(0x0006) != null) return "Perangkat Microsoft/Windows"
        if (record?.getManufacturerSpecificData(0x0075) != null) return nameCategory(name) ?: "Perangkat Samsung"
        if (record?.getManufacturerSpecificData(0x00E0) != null) return nameCategory(name) ?: "Perangkat Google/Android"
        return nameCategory(name) ?: "Perangkat Bluetooth LE"
    }

    // ---------- Bluetooth klasik ----------

    fun classicCategory(majorClass: Int?, name: String?): String = when (majorClass) {
        BluetoothClass.Device.Major.PHONE -> "Ponsel"
        BluetoothClass.Device.Major.COMPUTER -> "Komputer / laptop"
        BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio/video (earphone, speaker, TV)"
        BluetoothClass.Device.Major.WEARABLE -> "Perangkat wearable"
        BluetoothClass.Device.Major.PERIPHERAL -> "Keyboard / mouse / periferal"
        BluetoothClass.Device.Major.IMAGING -> "Kamera / printer"
        BluetoothClass.Device.Major.HEALTH -> "Alat kesehatan"
        BluetoothClass.Device.Major.NETWORKING -> "Perangkat jaringan"
        BluetoothClass.Device.Major.TOY -> "Mainan"
        else -> nameCategory(name) ?: "Perangkat Bluetooth"
    }

    private fun String.hasAny(vararg words: String): Boolean = words.any { this.contains(it) }

    fun nameCategory(name: String?): String? {
        val n = name?.lowercase() ?: return null
        return when {
            n.hasAny("cam", "ipc", "v380", "spy") -> "Kamera (kemungkinan)"
            n.hasAny("watch", "band", "amazfit", "fitbit", "gt2", "gt3", "gt4") -> "Jam / gelang pintar"
            n.hasAny("buds", "airpods", "pods", "headset", "earphone", "tws", "jbl", "speaker",
                "soundcore", "wh-", "wf-", "qcy", "baseus", "bose") -> "Audio (earphone/speaker)"
            n.hasAny("bravia", "[tv]", "smart tv", "android tv", "tv ") -> "Televisi"
            n.hasAny("keyboard", "mouse", "logi") -> "Keyboard / mouse"
            n.hasAny("obd") -> "Perangkat kendaraan (OBD)"
            n.hasAny("iphone", "galaxy", "redmi", "oppo", "vivo", "realme", "infinix",
                "poco", "pixel", "xiaomi", "phone") -> "Ponsel"
            n.hasAny("laptop", "desktop-", "macbook", "thinkpad") -> "Komputer / laptop"
            else -> null
        }
    }

    fun isSuspiciousName(name: String?): Boolean {
        val n = name?.lowercase() ?: return false
        return n.hasAny("cam", "ipc", "v380", "spy", "dvr", "hidden")
    }

    // ---------- Wi-Fi ----------

    private val CAMERA_SSID = Regex(
        "(cam|ipc|hik|v380|^mv\\d|yi-|wansview|ezviz|imou|tapo_c|dashcam|dvr|spy|hdwifi|ap-cam|jxlcam|lookcam)",
        RegexOption.IGNORE_CASE,
    )

    fun isCameraSsid(ssid: String?): Boolean = ssid != null && CAMERA_SSID.containsMatchIn(ssid)

    fun wifiCategory(ssid: String?): String {
        val s = ssid?.lowercase().orEmpty()
        return when {
            s.isBlank() -> "Jaringan tersembunyi"
            isCameraSsid(ssid) -> "Kamera Wi-Fi (kemungkinan)"
            s.startsWith("direct-") -> "Wi-Fi Direct (printer/TV/ponsel)"
            s.hasAny("androidap", "iphone", "redmi", "galaxy", "oppo", "vivo", "realme",
                "infinix", "poco", "xiaomi", "hotspot") -> "Hotspot ponsel"
            s.hasAny("esp", "tuya", "smartlife", "sonoff", "shelly") -> "Perangkat IoT / modul rakitan"
            s.hasAny("tv", "bravia") -> "Televisi"
            else -> "Router / access point"
        }
    }

    fun wifiChannel(freq: Int): Int? = when (freq) {
        2484 -> 14
        in 2412..2472 -> (freq - 2407) / 5
        in 5000..5900 -> (freq - 5000) / 5
        in 5925..7125 -> (freq - 5950) / 5
        else -> null
    }

    fun wifiBand(freq: Int): String = when {
        freq < 3000 -> "2,4 GHz"
        freq < 5925 -> "5 GHz"
        else -> "6 GHz"
    }

    // ---------- Pabrikan dari alamat MAC (OUI) ----------

    private val OUI = mapOf(
        "B8:27:EB" to "Raspberry Pi", "DC:A6:32" to "Raspberry Pi", "E4:5F:01" to "Raspberry Pi",
        "24:0A:C4" to "Espressif (modul ESP32)", "30:AE:A4" to "Espressif (modul ESP32)",
        "24:6F:28" to "Espressif (modul ESP32)", "A4:CF:12" to "Espressif (modul ESP)",
        "84:F3:EB" to "Espressif (modul ESP8266)", "BC:DD:C2" to "Espressif (modul ESP)",
        "3C:71:BF" to "Espressif (modul ESP32)", "8C:AA:B5" to "Espressif (modul ESP)",
        "44:19:B6" to "Hikvision (kamera)", "C0:56:E3" to "Hikvision (kamera)",
        "BC:AD:28" to "Hikvision (kamera)", "4C:BD:8F" to "Hikvision (kamera)",
        "3C:EF:8C" to "Dahua (kamera)", "E0:50:8B" to "Dahua (kamera)", "90:02:A9" to "Dahua (kamera)",
    )

    /** @param checkRandom true untuk Wi-Fi: tandai alamat acak (biasanya hotspot ponsel). */
    fun vendor(mac: String, checkRandom: Boolean): String? {
        if (mac.length < 8) return null
        val first = mac.substring(0, 2).toIntOrNull(16) ?: return null
        if (checkRandom && (first and 0x02) != 0) return "Alamat acak (privasi)"
        return OUI[mac.substring(0, 8).uppercase()]
    }

    /** Modul ESP dan merek kamera sering dipakai pada kamera mini/tersembunyi. */
    fun isSuspiciousVendor(vendor: String?): Boolean =
        vendor != null && (vendor.contains("kamera") || vendor.contains("Espressif"))

    // ---------- Jaringan lokal (dari port yang terbuka) ----------

    val PORT_NAMES = mapOf(
        80 to "web", 443 to "web aman", 8080 to "web", 554 to "RTSP video",
        8000 to "Hikvision", 37777 to "Dahua", 34567 to "DVR", 8899 to "ONVIF",
        9100 to "printer", 8008 to "Cast", 8009 to "Cast", 62078 to "iOS",
        5555 to "ADB", 22 to "SSH", 445 to "berbagi file", 1883 to "MQTT",
    )

    fun lanCategory(ports: List<Int>, isGateway: Boolean): Pair<String, Boolean> {
        val p = ports.toSet()
        return when {
            isGateway -> "Router (gerbang jaringan)" to false
            p.any { it in setOf(554, 8000, 37777, 34567, 8899) } -> "Kamera IP / DVR (kemungkinan)" to true
            62078 in p -> "iPhone / iPad" to false
            8008 in p || 8009 in p -> "Chromecast / Smart TV" to false
            9100 in p -> "Printer" to false
            5555 in p -> "Perangkat Android / Android TV" to false
            445 in p -> "Komputer (berbagi file)" to false
            22 in p -> "Komputer / server / Raspberry Pi" to false
            1883 in p -> "Hub IoT (MQTT)" to false
            p.any { it in setOf(80, 443, 8080) } -> "Perangkat dengan panel web (IoT/router)" to false
            else -> "Perangkat aktif (sering ponsel/laptop)" to false
        }
    }
}
