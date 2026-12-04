package id.oktav.sinyalradar.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import id.oktav.sinyalradar.model.Device
import id.oktav.sinyalradar.model.SourceType
import id.oktav.sinyalradar.model.kind
import org.json.JSONArray
import org.json.JSONObject

private const val RADAR_URL = "https://appassets.androidplatform.net/assets/radar/index.html"

/** WebView yang menampilkan radar 3D (three.js, dari folder assets — sepenuhnya offline). */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class RadarWebView(context: Context) : WebView(context) {

    var onTrack: ((String) -> Unit)? = null
    private var ready = false
    private var pending: String? = null

    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    init {
        setBackgroundColor(0xFF050A14.toInt())
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        overScrollMode = OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)

            // Radar tidak pernah membuka halaman lain.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
        }
        addJavascriptInterface(Bridge(), "Android")
        loadUrl(RADAR_URL)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun track(key: String) {
            post { onTrack?.invoke(key) }
        }

        @JavascriptInterface
        fun ready() {
            post {
                ready = true
                pending?.let { push(it) }
            }
        }
    }

    fun push(json: String) {
        if (!ready) {
            pending = json
            return
        }
        pending = null
        evaluateJavascript("window.SR&&SR.update($json)", null)
    }
}

/** Data perangkat dalam bentuk JSON untuk radar.js. */
fun radarJson(devices: Collection<Device>, now: Long, scanning: Boolean): String {
    val arr = JSONArray()
    for (d in devices) {
        val age = ((now - d.lastSeen) / 1000).coerceAtLeast(0)
        if (d.type != SourceType.LAN && age > 25) continue
        val o = JSONObject()
        o.put("key", d.key)
        o.put("name", d.name?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        o.put("cat", d.category)
        o.put("nsrc", d.nameSource ?: JSONObject.NULL)
        o.put("kind", d.kind.name)
        o.put("type", if (d.type == SourceType.BT_CLASSIC) "BT" else d.type.name)
        o.put("typeLabel", d.type.label)
        o.put("addr", d.address)
        o.put("vendor", d.vendor ?: JSONObject.NULL)
        o.put("det", d.details ?: JSONObject.NULL)
        o.put("rssi", d.rssi ?: JSONObject.NULL)
        val dist = d.estimatedDistanceM()
        o.put("dist", if (dist == null || dist.isNaN() || dist.isInfinite()) JSONObject.NULL else dist)
        o.put("age", age)
        o.put("sus", d.suspicious)
        o.put("trk", d.isTracker)
        o.put("fol", d.followAlert)
        arr.put(o)
    }
    return JSONObject().put("scanning", scanning).put("devices", arr).toString()
}

@Composable
fun Radar3DScreen(
    webView: RadarWebView,
    devices: List<Device>,
    now: Long,
    scanning: Boolean,
    onTrack: (String) -> Unit,
) {
    webView.onTrack = onTrack
    val json = remember(devices, now / 1000, scanning) { radarJson(devices, now, scanning) }
    LaunchedEffect(json) { webView.push(json) }

    DisposableEffect(webView) {
        webView.onResume()
        onDispose { webView.onPause() }
    }

    AndroidView(
        factory = {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView
        },
        modifier = Modifier.fillMaxSize(),
    )
}
