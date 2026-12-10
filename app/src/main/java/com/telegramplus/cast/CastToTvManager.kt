package com.telegramplus.cast

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.media.MediaRouter
import android.net.Uri
import android.net.wifi.WifiManager
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets

enum class CastDeviceKind {
    DLNA_RENDERER,
    CHROMECAST_OR_ROUTER,
    WIRELESS_DISPLAY
}

data class DiscoveredCastDevice(
    val id: String,
    val name: String,
    val kind: CastDeviceKind,
    val subtitle: String,
    val avTransportControlUrl: String? = null,
    val hostAddress: String? = null
)

data class CastSessionState(
    val isScanning: Boolean = false,
    val devices: List<DiscoveredCastDevice> = emptyList(),
    val activeDevice: DiscoveredCastDevice? = null,
    val isCasting: Boolean = false,
    val statusMessage: String? = null,
    val error: String? = null
)

/**
 * Discovers real LAN UPnP/DLNA MediaRenderer TVs (via SSDP multicast + device XML + SOAP AVTransport)
 * alongside Android MediaRouter / DisplayManager wireless routes and provides safe Miracast /
 * External TV Player controls. Uses direct TCP sockets for private LAN RFC1918 renderers so
 * public HTTPS NetworkSecurityConfig remains strict.
 */
class CastToTvManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(CastSessionState())
    val state: StateFlow<CastSessionState> = _state.asStateFlow()

    fun startDiscovery() {
        if (_state.value.isScanning) return
        _state.update { it.copy(isScanning = true, error = null, statusMessage = "Ağdaki TV ve Cast cihazları taranıyor...") }

        scope.launch {
            val found = LinkedHashMap<String, DiscoveredCastDevice>()

            // 1. Android MediaRouter / Wireless Display routes
            runCatching { discoverAndroidMediaRoutes() }.getOrDefault(emptyList()).forEach { dev ->
                found[dev.id] = dev
            }

            // 2. Real LAN SSDP UPnP MediaRenderer discovery
            runCatching { discoverDlnaRenderersViaSsdp() }.getOrDefault(emptyList()).forEach { dev ->
                found[dev.id] = dev
            }

            _state.update {
                it.copy(
                    isScanning = false,
                    devices = found.values.toList(),
                    statusMessage = if (found.isEmpty()) {
                        "Ağda DLNA/Cast cihazı algılanmadı. Sistem Ekran Yansıtma veya Harici TV Oynatıcı kullanabilirsiniz."
                    } else {
                        "${found.size} cihaz bulundu."
                    }
                )
            }
        }
    }

    fun castMediaToDevice(
        device: DiscoveredCastDevice,
        title: String,
        streamUrl: String
    ) {
        if (device.kind != CastDeviceKind.DLNA_RENDERER || device.avTransportControlUrl.isNullOrBlank()) {
            _state.update {
                it.copy(
                    activeDevice = device,
                    isCasting = true,
                    statusMessage = "${device.name} için sistem yayın yönlendirmesi açılıyor..."
                )
            }
            openSystemCastSettings()
            return
        }

        _state.update { it.copy(statusMessage = "${device.name} cihazına video gönderiliyor...", error = null) }
        scope.launch {
            val controlUrl = device.avTransportControlUrl
            val setUriRes = sendDlnaSoapAction(
                controlUrl = controlUrl,
                action = "SetAVTransportURI",
                bodyXml = buildSetAvTransportUriBody(streamUrl, title)
            )
            if (setUriRes.isFailure) {
                _state.update {
                    it.copy(
                        isCasting = false,
                        error = "TV'ye gönderim başarısız: ${setUriRes.exceptionOrNull()?.message ?: "Bağlantı hatası"}"
                    )
                }
                return@launch
            }
            val playRes = sendDlnaSoapAction(
                controlUrl = controlUrl,
                action = "Play",
                bodyXml = """
                    <u:Play xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                        <InstanceID>0</InstanceID>
                        <Speed>1</Speed>
                    </u:Play>
                """.trimIndent()
            )
            if (playRes.isSuccess) {
                _state.update {
                    it.copy(
                        activeDevice = device,
                        isCasting = true,
                        error = null,
                        statusMessage = "${device.name} üzerinde oynatılıyor"
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isCasting = false,
                        error = "TV oynatmayı başlatamadı: ${playRes.exceptionOrNull()?.message}"
                    )
                }
            }
        }
    }

    fun stopCasting() {
        val active = _state.value.activeDevice
        val controlUrl = active?.avTransportControlUrl
        if (controlUrl.isNullOrBlank()) {
            _state.update { it.copy(activeDevice = null, isCasting = false, statusMessage = "Yansıtma durduruldu") }
            return
        }
        scope.launch {
            runCatching {
                sendDlnaSoapAction(
                    controlUrl = controlUrl,
                    action = "Stop",
                    bodyXml = """
                        <u:Stop xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                            <InstanceID>0</InstanceID>
                        </u:Stop>
                    """.trimIndent()
                )
            }
            _state.update { it.copy(activeDevice = null, isCasting = false, statusMessage = "TV yansıtması durduruldu") }
        }
    }

    fun openSystemCastSettings(): Boolean {
        val candidates = listOf(
            Intent(Settings.ACTION_CAST_SETTINGS),
            Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = intent.resolveActivity(appContext.packageManager)
            if (resolved != null) {
                runCatching {
                    appContext.startActivity(intent)
                    return true
                }
            }
        }
        return false
    }

    fun openInExternalTvPlayer(title: String, streamUrl: String): Boolean {
        if (streamUrl.isBlank()) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(streamUrl), "video/*")
                putExtra("title", title)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "TV / Harici Oynatıcı Seç").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun discoverAndroidMediaRoutes(): List<DiscoveredCastDevice> {
        val list = ArrayList<DiscoveredCastDevice>()
        val router = appContext.getSystemService(Context.MEDIA_ROUTER_SERVICE) as? MediaRouter
        if (router != null) {
            val count = router.routeCount
            for (i in 0 until count) {
                val route = router.getRouteAt(i) ?: continue
                if (route == router.defaultRoute) continue
                val name = route.name?.toString()?.trim().orEmpty()
                if (name.isBlank()) continue
                val isWireless = (route.supportedTypes and MediaRouter.ROUTE_TYPE_LIVE_VIDEO) != 0
                list.add(
                    DiscoveredCastDevice(
                        id = "route_${name.lowercase()}_$i",
                        name = name,
                        kind = if (isWireless) CastDeviceKind.WIRELESS_DISPLAY else CastDeviceKind.CHROMECAST_OR_ROUTER,
                        subtitle = route.description?.toString()?.takeIf { it.isNotBlank() } ?: "Sistem Yayın / Cast Cihazı"
                    )
                )
            }
        }
        val displayManager = appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        displayManager?.displays?.forEach { display ->
            if (display.displayId != android.view.Display.DEFAULT_DISPLAY) {
                val id = "display_${display.displayId}"
                if (list.none { it.id == id }) {
                    list.add(
                        DiscoveredCastDevice(
                            id = id,
                            name = display.name.ifBlank { "Harici Ekran ${display.displayId}" },
                            kind = CastDeviceKind.WIRELESS_DISPLAY,
                            subtitle = "Bağlı Harici / Kablosuz Ekran"
                        )
                    )
                }
            }
        }
        return list
    }

    private fun discoverDlnaRenderersViaSsdp(): List<DiscoveredCastDevice> {
        val wifiManager = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching { wifiManager?.createMulticastLock("telegramplus_ssdp_cast") }.getOrNull()
        runCatching { multicastLock?.setReferenceCounted(true); multicastLock?.acquire() }

        val locations = LinkedHashSet<String>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                soTimeout = 1600
                reuseAddress = true
            }
            val group = InetAddress.getByName("239.255.255.250")
            val searchTargets = listOf(
                "urn:schemas-upnp-org:device:MediaRenderer:1",
                "urn:schemas-upnp-org:service:AVTransport:1"
            )
            searchTargets.forEach { st ->
                val payload = (
                    "M-SEARCH * HTTP/1.1\r\n" +
                        "HOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\n" +
                        "MX: 2\r\n" +
                        "ST: $st\r\n\r\n"
                    ).toByteArray(StandardCharsets.UTF_8)
                val packet = DatagramPacket(payload, payload.size, group, 1900)
                socket.send(packet)
            }

            val deadline = System.currentTimeMillis() + 2400L
            val buf = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                val resp = DatagramPacket(buf, buf.size)
                runCatching { socket.receive(resp) }.onFailure { break }
                val text = String(resp.data, 0, resp.length, StandardCharsets.UTF_8)
                val locLine = text.lineSequence().firstOrNull {
                    it.startsWith("LOCATION:", ignoreCase = true)
                }
                val location = locLine?.substringAfter(':')?.trim()
                if (!location.isNullOrBlank()) {
                    locations.add(location)
                }
            }
        } finally {
            runCatching { socket?.close() }
            runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
        }

        return locations.mapNotNull { location ->
            parseDlnaRendererDescription(location)
        }
    }

    private fun parseDlnaRendererDescription(locationUrl: String): DiscoveredCastDevice? {
        val xml = executeLanHttpRequest(method = "GET", url = locationUrl, headers = emptyMap(), body = null)
            .getOrNull() ?: return null
        if (!xml.contains("AVTransport", ignoreCase = true)) return null

        val friendlyName = extractXmlTag(xml, "friendlyName")?.ifBlank { null }
            ?: runCatching { URI(locationUrl).host }.getOrNull()
            ?: "DLNA Akıllı TV"
        val controlPath = extractAvTransportControlUrl(xml) ?: return null
        val controlUrl = resolveUrl(locationUrl, controlPath)
        val host = runCatching { URI(locationUrl).host }.getOrNull()

        return DiscoveredCastDevice(
            id = "dlna_${controlUrl.hashCode()}",
            name = friendlyName,
            kind = CastDeviceKind.DLNA_RENDERER,
            subtitle = "DLNA / UPnP TV${if (!host.isNullOrBlank()) " • $host" else ""}",
            avTransportControlUrl = controlUrl,
            hostAddress = host
        )
    }

    private fun sendDlnaSoapAction(
        controlUrl: String,
        action: String,
        bodyXml: String
    ): Result<String> {
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                <s:Body>$bodyXml</s:Body>
            </s:Envelope>
        """.trimIndent()
        val headers = mapOf(
            "Content-Type" to "text/xml; charset=\"utf-8\"",
            "SOAPACTION" to "\"urn:schemas-upnp-org:service:AVTransport:1#$action\""
        )
        return executeLanHttpRequest(
            method = "POST",
            url = controlUrl,
            headers = headers,
            body = envelope
        )
    }

    private fun buildSetAvTransportUriBody(streamUrl: String, title: String): String {
        val escapedUrl = escapeXml(streamUrl)
        val escapedTitle = escapeXml(title.ifBlank { "Telegram TV+" })
        val didl = escapeXml(
            "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
                "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
                "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
                "<item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
                "<dc:title>$escapedTitle</dc:title>" +
                "<upnp:class>object.item.videoItem</upnp:class>" +
                "<res protocolInfo=\"http-get:*:video/mp4:*\">$escapedUrl</res>" +
                "</item></DIDL-Lite>"
        )
        return """
            <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                <InstanceID>0</InstanceID>
                <CurrentURI>$escapedUrl</CurrentURI>
                <CurrentURIMetaData>$didl</CurrentURIMetaData>
            </u:SetAVTransportURI>
        """.trimIndent()
    }

    private fun executeLanHttpRequest(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?
    ): Result<String> = runCatching {
        val uri = URI(url)
        val host = uri.host ?: throw IllegalArgumentException("Geçersiz URL: $url")
        val addr = InetAddress.getByName(host)
        if (!addr.isSiteLocalAddress && !addr.isLoopbackAddress) {
            throw SecurityException("DLNA yalnızca yerel ağ cihazlarına izin verir.")
        }
        val port = if (uri.port > 0) uri.port else 80
        val path = buildString {
            append(uri.rawPath.ifBlank { "/" })
            if (!uri.rawQuery.isNullOrBlank()) {
                append("?").append(uri.rawQuery)
            }
        }
        val bodyBytes = body?.toByteArray(StandardCharsets.UTF_8) ?: ByteArray(0)
        Socket().use { sock ->
            sock.soTimeout = 4000
            sock.connect(InetSocketAddress(addr, port), 3500)
            val out = sock.getOutputStream()
            val req = buildString {
                append("$method $path HTTP/1.1\r\n")
                append("Host: $host:$port\r\n")
                append("Connection: close\r\n")
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                if (bodyBytes.isNotEmpty()) {
                    append("Content-Length: ${bodyBytes.size}\r\n")
                }
                append("\r\n")
            }
            out.write(req.toByteArray(StandardCharsets.UTF_8))
            if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
            out.flush()

            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
            val raw = reader.readText()
            val statusLine = raw.lineSequence().firstOrNull().orEmpty()
            val statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: 500
            val responseBody = raw.substringAfter("\r\n\r\n", raw.substringAfter("\n\n", ""))
            if (statusCode !in 200..299) {
                throw IllegalStateException("TV HTTP $statusCode yanıtı döndürdü")
            }
            responseBody
        }
    }

    private fun extractXmlTag(xml: String, tagName: String): String? {
        val regex = Regex("<$tagName(?:\\s[^>]*)?>(.*?)</$tagName>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return regex.find(xml)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun extractAvTransportControlUrl(xml: String): String? {
        val serviceRegex = Regex("<service>(.*?)</service>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        serviceRegex.findAll(xml).forEach { match ->
            val block = match.groupValues[1]
            if (block.contains("AVTransport", ignoreCase = true)) {
                val ctrl = extractXmlTag(block, "controlURL")
                if (!ctrl.isNullOrBlank()) return ctrl
            }
        }
        return null
    }

    private fun resolveUrl(baseUrl: String, relPath: String): String {
        if (relPath.startsWith("http://", true) || relPath.startsWith("https://", true)) return relPath
        val base = URI(baseUrl)
        return base.resolve(relPath).toString()
    }

    private fun escapeXml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
