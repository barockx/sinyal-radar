package id.oktav.sinyalradar.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.bluetooth.le.ScanResult as BleResult
import android.net.wifi.ScanResult as WifiResult

/** Memindai perangkat Bluetooth Low Energy (pelacak, jam pintar, earphone, IoT). */
@SuppressLint("MissingPermission")
class BleScanner(context: Context, private val onResult: (BleResult) -> Unit) {
    private val adapter: BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter
    private var callback: ScanCallback? = null

    fun start(): Boolean {
        val a = adapter ?: return false
        if (!safeEnabled(a)) return false
        val scanner = a.bluetoothLeScanner ?: return false
        stop()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: BleResult) = onResult(result)
            override fun onBatchScanResults(results: MutableList<BleResult>) = results.forEach(onResult)
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0)
            .build()
        return try {
            scanner.startScan(null, settings, cb)
            callback = cb
            true
        } catch (e: Exception) {
            false
        }
    }

    fun stop() {
        val cb = callback ?: return
        try {
            adapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (_: Exception) {
        }
        callback = null
    }
}

/** Memindai perangkat Bluetooth klasik (ponsel, laptop, speaker, mobil). */
@SuppressLint("MissingPermission")
class ClassicScanner(
    private val context: Context,
    private val onFound: (BluetoothDevice, Int?, String?) -> Unit,
    private val onName: (BluetoothDevice, String) -> Unit,
) {
    private val adapter: BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter
    private var active = false
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val dev = IntentCompat.getParcelableExtra(
                        intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
                    ) ?: return
                    val raw = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)?.takeIf { it.isNotBlank() }
                    onFound(dev, if (raw == Short.MIN_VALUE.toInt()) null else raw, name)
                }
                BluetoothDevice.ACTION_NAME_CHANGED -> {
                    val dev = IntentCompat.getParcelableExtra(
                        intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
                    ) ?: return
                    val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)?.takeIf { it.isNotBlank() } ?: return
                    onName(dev, name)
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> if (active) discover()
            }
        }
    }

    fun start() {
        val a = adapter ?: return
        if (!safeEnabled(a)) return
        active = true
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothDevice.ACTION_NAME_CHANGED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            registered = true
        }
        discover()
    }

    private fun discover() {
        val a = adapter ?: return
        try {
            if (!a.isDiscovering) a.startDiscovery()
        } catch (_: Exception) {
        }
    }

    fun stop() {
        active = false
        try {
            adapter?.cancelDiscovery()
        } catch (_: Exception) {
        }
        if (registered) {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
            registered = false
        }
    }
}

/** Memindai jaringan Wi-Fi di sekitar (router, hotspot, kamera Wi-Fi). */
@SuppressLint("MissingPermission")
class WifiScanner(
    context: Context,
    private val scope: CoroutineScope,
    private val onResults: (List<WifiResult>) -> Unit,
) {
    private val appContext = context.applicationContext
    private val wifiManager: WifiManager? = appContext.getSystemService(WifiManager::class.java)
    private var job: Job? = null
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = deliver()
    }

    private fun deliver() {
        try {
            wifiManager?.scanResults?.let(onResults)
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    fun start() {
        val wm = wifiManager ?: return
        if (!registered) {
            ContextCompat.registerReceiver(
                appContext, receiver,
                IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                ContextCompat.RECEIVER_EXPORTED,
            )
            registered = true
        }
        job?.cancel()
        job = scope.launch {
            while (isActive) {
                deliver()
                try {
                    wm.startScan()
                } catch (_: Exception) {
                }
                // Android membatasi pemindaian Wi-Fi ±4 kali per 2 menit.
                delay(30_000)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        if (registered) {
            try {
                appContext.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
            registered = false
        }
    }
}

/** Mencatat lokasi kasar untuk mendeteksi pelacak yang ikut berpindah bersama pengguna. */
@SuppressLint("MissingPermission")
class LocationTracker(context: Context) {
    private val lm: LocationManager? = context.getSystemService(LocationManager::class.java)

    @Volatile
    var current: Location? = null
        private set

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            current = location
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
        }

        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    fun start() {
        val m = lm ?: return
        try {
            current = m.getProviders(true)
                .mapNotNull { m.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
            val provider = when {
                m.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                m.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> LocationManager.PASSIVE_PROVIDER
            }
            m.requestLocationUpdates(provider, 20_000L, 25f, listener, Looper.getMainLooper())
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            lm?.removeUpdates(listener)
        } catch (_: Exception) {
        }
    }
}

private fun safeEnabled(adapter: BluetoothAdapter): Boolean =
    try {
        adapter.isEnabled
    } catch (e: Exception) {
        false
    }
