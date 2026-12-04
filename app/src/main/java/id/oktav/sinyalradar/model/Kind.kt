package id.oktav.sinyalradar.model

/** Jenis perangkat untuk ikon dan model 3D di radar. Nama enum dipakai juga di radar.js. */
enum class Kind(val emoji: String, val label: String) {
    PHONE("📱", "Ponsel"),
    COMPUTER("💻", "Komputer"),
    AUDIO("🎧", "Audio"),
    WATCH("⌚", "Jam pintar"),
    TV("📺", "TV"),
    ROUTER("📡", "Router / AP"),
    HOTSPOT("📶", "Hotspot"),
    CAMERA("📷", "Kamera"),
    TRACKER("🏷️", "Pelacak"),
    PRINTER("🖨️", "Printer"),
    PERIPHERAL("⌨️", "Keyboard / mouse"),
    IOT("🔌", "IoT"),
    CAR("🚗", "Kendaraan"),
    HEALTH("🩺", "Kesehatan"),
    BEACON("📍", "Beacon"),
    BLUETOOTH("🔵", "Bluetooth"),
    NETWORK("🌐", "Jaringan"),
}

val Device.kind: Kind
    get() {
        if (isTracker) return Kind.TRACKER
        val c = category.lowercase()
        fun has(vararg w: String) = w.any { c.contains(it) }
        return when {
            has("kamera") -> Kind.CAMERA
            has("perangkat aktif") -> Kind.NETWORK
            has("wi-fi direct", "tersembunyi") -> Kind.ROUTER
            has("televisi", "smart tv", "apple tv", "chromecast", "android tv") -> Kind.TV
            has("hotspot") -> Kind.HOTSPOT
            has("ponsel", "iphone") -> Kind.PHONE
            has("komputer", "laptop", "windows") -> Kind.COMPUTER
            has("airpods", "audio") -> Kind.AUDIO
            has("jam", "wearable") -> Kind.WATCH
            has("iot", "esp", "mqtt", "panel web", "rakitan") -> Kind.IOT
            has("router", "access point", "gerbang") -> Kind.ROUTER
            has("printer") -> Kind.PRINTER
            has("keyboard", "periferal") -> Kind.PERIPHERAL
            has("kendaraan") -> Kind.CAR
            has("kesehatan") -> Kind.HEALTH
            has("beacon") -> Kind.BEACON
            has("perangkat jaringan") -> Kind.ROUTER
            type == SourceType.LAN -> Kind.NETWORK
            type == SourceType.WIFI -> Kind.ROUTER
            else -> Kind.BLUETOOTH
        }
    }
