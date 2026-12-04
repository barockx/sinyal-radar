package id.oktav.sinyalradar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.oktav.sinyalradar.data.DeviceStore
import id.oktav.sinyalradar.model.Device
import id.oktav.sinyalradar.model.SourceType
import id.oktav.sinyalradar.scan.BleScanner
import id.oktav.sinyalradar.scan.ClassicScanner
import id.oktav.sinyalradar.scan.Identify
import id.oktav.sinyalradar.scan.LanScanner
import id.oktav.sinyalradar.scan.LocationTracker
import id.oktav.sinyalradar.scan.MdnsDiscovery
import id.oktav.sinyalradar.scan.NetName
import id.oktav.sinyalradar.scan.Ssdp
import id.oktav.sinyalradar.scan.WifiScanner
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import android.bluetooth.le.ScanResult as BleResult
import android.net.wifi.ScanResult as WifiResult

object Permissions {
    fun required(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list += Manifest.permission.BLUETOOTH_SCAN
            list += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list += Manifest.permission.NEARBY_WIFI_DEVICES
        }
        return list.toTypedArray()
    }

    fun allGranted(context: Context): Boolean = required().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

data class SystemStatus(
    val permissionsOk: Boolean = true,
    val noBluetooth: Boolean = false,
    val bluetoothOff: Boolean = false,
    val locationOff: Boolean = false,
    val wifiOff: Boolean = false,
)

@OptIn(FlowPreview::class)
class ScanViewModel(app: Application) : AndroidViewModel(app) {

    /** Daftar perangkat, diperbarui paling cepat 2x per detik agar layar tetap ringan. */
    val devices: StateFlow<Map<String, Device>> = DeviceStore.devices
        .sample(500)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _status = MutableStateFlow(SystemStatus())
    val status: StateFlow<SystemStatus> = _status.asStateFlow()

    private val _lanProgress = MutableStateFlow<Int?>(null)
    val lanProgress: StateFlow<Int?> = _lanProgress.asStateFlow()

    private val _lanMessage = MutableStateFlow<String?>(null)
    val lanMessage: StateFlow<String?> = _lanMessage.asStateFlow()

    private val _trackedKey = MutableStateFlow<String?>(null)
    val trackedKey: StateFlow<String?> = _trackedKey.asStateFlow()

    private val _trackHistory = MutableStateFlow<List<Int>>(emptyList())
    val trackHistory: StateFlow<List<Int>> = _trackHistory.asStateFlow()

    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    private val location = LocationTracker(app)
    private val ble = BleScanner(app) { onBle(it) }
    private val classic = ClassicScanner(
        app,
        onFound = { dev, rssi, name -> onClassic(dev, rssi, name) },
        onName = { dev, name -> onClassicName(dev, name) },
    )
    private val mdns = MdnsDiscovery(app, viewModelScope) { onNetName(it) }

    /** Nama perangkat yang pernah dipasangkan dengan HP ini (alamat → nama/alias). */
    private var bondedNames: Map<String, String> = emptyMap()
    private val wifi = WifiScanner(app, viewModelScope) { onWifi(it) }
    private var lanJob: Job? = null

    init {
        viewModelScope.launch {
            while (true) {
                _now.value = System.currentTimeMillis()
                delay(1000)
            }
        }
        refreshStatus()
    }

    private val ctx: Context get() = getApplication<Application>()

    fun refreshStatus() {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        val btOn = try {
            adapter?.isEnabled == true
        } catch (_: Exception) {
            false
        }
        val lm = ctx.getSystemService(LocationManager::class.java)
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
        _status.value = SystemStatus(
            permissionsOk = Permissions.allGranted(ctx),
            noBluetooth = adapter == null,
            bluetoothOff = adapter != null && !btOn,
            locationOff = lm != null && !LocationManagerCompat.isLocationEnabled(lm),
            wifiOff = wm != null && !wm.isWifiEnabled,
        )
    }

    fun toggle() {
        if (_scanning.value) stop() else start()
    }

    fun start() {
        refreshStatus()
        _scanning.value = true
        loadBonded()
        location.start()
        mdns.start()
        ble.start()
        if (_trackedKey.value == null) classic.start()
        wifi.start()
        if (lanJob?.isActive != true) startLan()
    }

    fun stop() {
        _scanning.value = false
        ble.stop()
        classic.stop()
        wifi.stop()
        location.stop()
        mdns.stop()
        lanJob?.cancel()
        _lanProgress.value = null
    }

    fun startLan() {
        lanJob?.cancel()
        lanJob = viewModelScope.launch {
            _lanMessage.value = null
            _lanProgress.value = 0
            val upnp = launch { Ssdp.discover(ctx) { onNetName(it) } }
            val message = LanScanner.scan(
                ctx,
                onProgress = { _lanProgress.value = it },
                onHost = { onLanHost(it) },
            )
            upnp.join()
            _lanMessage.value = message
            _lanProgress.value = null
        }
    }

    fun track(key: String) {
        _trackedKey.value = key
        _trackHistory.value = emptyList()
        // Pemindaian Bluetooth klasik mengganggu ketepatan BLE, jadi dihentikan saat melacak.
        classic.stop()
        if (!_scanning.value) start()
    }

    fun stopTracking() {
        _trackedKey.value = null
        _trackHistory.value = emptyList()
        if (_scanning.value) classic.start()
    }

    fun clear() {
        DeviceStore.clear()
        _trackHistory.value = emptyList()
    }

    override fun onCleared() {
        stop()
        super.onCleared()
    }

    // ---------------- Pengolahan hasil pindai ----------------

    private inline fun <T> safe(block: () -> T): T? = try {
        block()
    } catch (_: Exception) {
        null
    }

    private fun pushHistory(key: String, rssi: Int?) {
        if (rssi == null || key != _trackedKey.value) return
        _trackHistory.update { (it + rssi).takeLast(90) }
    }

    @SuppressLint("MissingPermission")
    private fun onBle(r: BleResult) {
        val now = System.currentTimeMillis()
        val record = r.scanRecord
        val address = r.device.address ?: return
        val advertised = record?.deviceName?.takeIf { it.isNotBlank() }
        val bonded = bondedNames[address]
        val cached = if (advertised == null && bonded == null) safe { r.device.name }?.takeIf { it.isNotBlank() } else null
        val name = bonded ?: advertised ?: cached
        val nameSource = when {
            bonded != null -> "Dipasangkan"
            advertised != null -> "Siaran Bluetooth"
            cached != null -> "Bluetooth"
            else -> null
        }
        val tracker = Identify.tracker(record)
        val vendor = Identify.vendor(address, checkRandom = false)
        val device = Device(
            key = "BLE:$address",
            type = SourceType.BLE,
            name = name,
            nameSource = nameSource,
            address = address,
            rssi = r.rssi,
            rawRssi = r.rssi,
            category = tracker ?: Identify.bleCategory(record, name),
            vendor = vendor,
            trackerType = tracker,
            firstSeen = now,
            lastSeen = now,
            suspicious = tracker != null || Identify.isSuspiciousName(name) ||
                Identify.isSuspiciousVendor(vendor),
        )
        DeviceStore.upsert(device, if (tracker != null) location.current else null)
        pushHistory(device.key, r.rssi)
    }

    @SuppressLint("MissingPermission")
    private fun onClassic(dev: BluetoothDevice, rssi: Int?, broadcastName: String?) {
        val now = System.currentTimeMillis()
        val address = dev.address ?: return
        val bonded = bondedNames[address]
        val cached = safe { dev.name }?.takeIf { it.isNotBlank() }
        val name = bonded ?: broadcastName ?: cached
        val nameSource = when {
            bonded != null -> "Dipasangkan"
            name != null -> "Siaran Bluetooth"
            else -> null
        }
        val major = safe { dev.bluetoothClass?.majorDeviceClass }
        val vendor = Identify.vendor(address, checkRandom = false)
        val device = Device(
            key = "BT:$address",
            type = SourceType.BT_CLASSIC,
            name = name,
            nameSource = nameSource,
            address = address,
            rssi = rssi,
            rawRssi = rssi,
            category = Identify.classicCategory(major, name),
            vendor = vendor,
            firstSeen = now,
            lastSeen = now,
            suspicious = Identify.isSuspiciousName(name) || Identify.isSuspiciousVendor(vendor),
        )
        DeviceStore.upsert(device)
        // Perangkat dual-mode memakai alamat yang sama untuk Bluetooth klasik dan BLE.
        if (name != null && nameSource != null) DeviceStore.rename("BLE:$address", name, nameSource)
        pushHistory(device.key, rssi)
    }

    private fun onClassicName(dev: BluetoothDevice, name: String) {
        val address = dev.address ?: return
        val source = if (bondedNames.containsKey(address)) "Dipasangkan" else "Siaran Bluetooth"
        DeviceStore.rename("BT:$address", bondedNames[address] ?: name, source)
        DeviceStore.rename("BLE:$address", bondedNames[address] ?: name, source)
    }

    @SuppressLint("MissingPermission")
    private fun loadBonded() {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val devices = safe { adapter.bondedDevices } ?: return
        val map = HashMap<String, String>()
        for (d in devices) {
            val address = safe { d.address } ?: continue
            val alias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) safe { d.alias } else null
            val name = alias?.takeIf { it.isNotBlank() } ?: safe { d.name }?.takeIf { it.isNotBlank() } ?: continue
            map[address] = name
        }
        bondedNames = map
    }

    /** Nama dari mDNS / UPnP untuk perangkat di jaringan Wi-Fi yang sama. */
    private fun onNetName(n: NetName) {
        val key = "LAN:${n.ip}"
        val existing = DeviceStore.devices.value[key]
        val now = System.currentTimeMillis()
        val genericCategory = existing == null ||
            existing.category.startsWith("Perangkat aktif") ||
            existing.category.startsWith("Perangkat dengan panel")
        val category = if (genericCategory || existing == null) n.categoryHint ?: existing?.category ?: "Perangkat jaringan" else existing.category
        val modelText = n.model?.let { "Model: $it" }
        val oldDetails: String? = existing?.details
        val details: String? = when {
            modelText == null -> oldDetails
            oldDetails == null -> modelText
            oldDetails.contains(modelText) -> oldDetails
            else -> "$oldDetails · $modelText"
        }
        DeviceStore.upsert(
            Device(
                key = key,
                type = SourceType.LAN,
                name = n.name,
                nameSource = n.source,
                address = n.ip,
                rssi = null,
                rawRssi = null,
                category = category,
                details = details,
                firstSeen = existing?.firstSeen ?: now,
                lastSeen = now,
                suspicious = existing?.suspicious ?: false,
            ),
        )
    }

    @Suppress("DEPRECATION")
    private fun onWifi(results: List<WifiResult>) {
        val now = System.currentTimeMillis()
        for (r in results) {
            val bssid = r.BSSID ?: continue
            val ssid = r.SSID?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
            val vendor = Identify.vendor(bssid, checkRandom = true)
            val channel = Identify.wifiChannel(r.frequency)
            val secured = r.capabilities?.let { it.contains("WPA") || it.contains("WEP") || it.contains("SAE") } ?: false
            val details = buildString {
                append(Identify.wifiBand(r.frequency))
                if (channel != null) append(" · kanal $channel")
                append(if (secured) " · terkunci" else " · terbuka")
            }
            val device = Device(
                key = "WIFI:$bssid",
                type = SourceType.WIFI,
                name = ssid,
                nameSource = if (ssid != null) "SSID Wi-Fi" else null,
                address = bssid,
                rssi = r.level,
                rawRssi = r.level,
                category = Identify.wifiCategory(ssid),
                frequencyMhz = r.frequency,
                vendor = vendor,
                details = details,
                firstSeen = now,
                lastSeen = now,
                suspicious = Identify.isCameraSsid(ssid) || Identify.isSuspiciousVendor(vendor),
            )
            DeviceStore.upsert(device)
            pushHistory(device.key, r.level)
        }
    }

    private fun onLanHost(host: LanScanner.Host) {
        val now = System.currentTimeMillis()
        val (category, suspicious) = Identify.lanCategory(host.openPorts, host.isGateway)
        val ports = host.openPorts.joinToString(", ") { p ->
            Identify.PORT_NAMES[p]?.let { "$p ($it)" } ?: p.toString()
        }
        DeviceStore.upsert(
            Device(
                key = "LAN:${host.ip}",
                type = SourceType.LAN,
                name = host.netbiosName ?: host.hostname,
                nameSource = when {
                    host.netbiosName != null -> "NetBIOS"
                    host.hostname != null -> "DNS lokal"
                    else -> null
                },
                address = host.ip,
                rssi = null,
                rawRssi = null,
                category = category,
                details = if (ports.isBlank()) "Semua port yang dicek tertutup" else "Port terbuka: $ports",
                firstSeen = now,
                lastSeen = now,
                suspicious = suspicious,
            ),
        )
    }
}
