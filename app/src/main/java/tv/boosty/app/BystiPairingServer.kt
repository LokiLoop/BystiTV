package tv.boosty.app

import android.content.Context
import android.net.ConnectivityManager
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ArrayBlockingQueue
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.concurrent.thread

/** AES-GCM sealing for the LAN session handoff; the key travels only inside the QR. */
internal object BystiPairingCrypto {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun newKey(): ByteArray = ByteArray(32).also(random::nextBytes)

    fun encodeKey(key: ByteArray): String =
        Base64.encodeToString(key, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun open(key: ByteArray, payload: String): String {
        val bytes = Base64.decode(payload.trim(), Base64.NO_WRAP)
        require(bytes.size > IV_BYTES) { "Pairing payload is too short" }
        val iv = bytes.copyOfRange(0, IV_BYTES)
        val body = bytes.copyOfRange(IV_BYTES, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        }
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)
}

internal data class BystiHttpRequest(val method: String, val path: String, val body: String) {
    fun formField(name: String): String? = body
        .split('&')
        .asSequence()
        .mapNotNull { pair ->
            val index = pair.indexOf('=')
            if (index <= 0) return@mapNotNull null
            val key = decode(pair.substring(0, index))
            if (key == name) decode(pair.substring(index + 1)) else null
        }
        .firstOrNull()
        ?.takeIf { it.isNotBlank() }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value.replace('+', ' '), "UTF-8") }.getOrDefault(value)
}

internal data class BystiHttpResponse(
    val status: Int,
    val body: String,
    val contentType: String = "text/plain; charset=utf-8"
) {
    companion object {
        fun html(body: String) = BystiHttpResponse(200, body, "text/html; charset=utf-8")
        fun ok() = BystiHttpResponse(200, "ok")
        fun badRequest() = BystiHttpResponse(400, "rejected")
        fun notFound() = BystiHttpResponse(404, "Not found")
    }
}

/** Tiny HTTP/1.1 server for the one phone that scans the pairing QR. */
internal class BystiMiniHttpServer(
    private val port: Int,
    private val onRequest: (BystiHttpRequest) -> BystiHttpResponse
) {
    @Volatile private var running = false
    private var socket: ServerSocket? = null
    private val clients = Collections.newSetFromMap(ConcurrentHashMap<Socket, Boolean>())
    private val workers = ThreadPoolExecutor(
        3, 3, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(24)
    )

    fun start(): Int {
        val bound = ServerSocket(port).apply { reuseAddress = true }
        socket = bound
        running = true
        thread(isDaemon = true, name = "bysti-pairing-http") {
            while (running) {
                val client = runCatching { bound.accept() }.getOrNull() ?: break
                clients += client
                try {
                    workers.execute {
                        try {
                            handle(client)
                        } finally {
                            clients.remove(client)
                            runCatching { client.close() }
                        }
                    }
                } catch (_: RejectedExecutionException) {
                    clients.remove(client)
                    runCatching { client.close() }
                }
            }
        }
        return bound.localPort
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
        clients.toList().forEach { runCatching { it.close() } }
        clients.clear()
        workers.shutdownNow()
    }

    private fun handle(client: Socket) {
        client.soTimeout = 8_000
        val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
        val requestLine = reader.readLine() ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?').ifBlank { "/" }

        var contentLength = 0
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val index = line.indexOf(':')
            if (index > 0 && line.substring(0, index).trim().equals("Content-Length", true)) {
                contentLength = line.substring(index + 1).trim().toIntOrNull() ?: 0
            }
        }

        val body = if (contentLength > 0) {
            val chars = CharArray(contentLength.coerceAtMost(256 * 1024))
            var offset = 0
            while (offset < chars.size) {
                val read = reader.read(chars, offset, chars.size - offset)
                if (read < 0) break
                offset += read
            }
            String(chars, 0, offset)
        } else ""

        val response = runCatching { onRequest(BystiHttpRequest(method, path, body)) }
            .getOrElse { BystiHttpResponse.badRequest() }
        val bytes = response.body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 ").append(response.status).append(' ')
            append(if (response.status == 200) "OK" else "Bad Request").append("\r\n")
            append("Content-Type: ").append(response.contentType).append("\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        BufferedOutputStream(client.getOutputStream()).use { out ->
            out.write(header)
            out.write(bytes)
            out.flush()
        }
    }
}

internal data class BystiPairingOffer(val url: String, val host: String, val port: Int)

internal sealed interface BystiPairingStartResult {
    data class Ready(val offer: BystiPairingOffer) : BystiPairingStartResult
    data class Failed(val message: String) : BystiPairingStartResult
}

/**
 * Serves the one-shot pairing page and accepts a session from a phone on the
 * same local network. The session is sealed with a key present only in the QR.
 */
internal class BystiPairingServer(private val context: Context) {
    private var server: BystiMiniHttpServer? = null
    private var secret: ByteArray? = null
    private var claimed: AtomicBoolean? = null
    private var advertisedHost: String? = null
    private var boundPort: Int = 0

    fun start(onSession: (auth: String, clientId: String) -> Unit): BystiPairingStartResult {
        stop()
        val host = lanAddress() ?: return BystiPairingStartResult.Failed(
            "Не удалось определить адрес телевизора в локальной сети. Проверьте Wi-Fi."
        )
        val key = BystiPairingCrypto.newKey()
        val encodedKey = BystiPairingCrypto.encodeKey(key)
        secret = key
        val oneShot = AtomicBoolean(false)
        claimed = oneShot

        val started = try {
            BystiMiniHttpServer(0) { request ->
                route(request, encodedKey, key, oneShot, onSession)
            }.also { server = it }.start()
        } catch (failure: Throwable) {
            stop()
            return BystiPairingStartResult.Failed(
                "Не удалось открыть порт подключения: ${failure.message ?: "неизвестная ошибка"}"
            )
        }

        advertisedHost = host
        boundPort = started
        val pageUrl = "http://$host:$started/p/$encodedKey"
        return BystiPairingStartResult.Ready(BystiPairingOffer(pageUrl, host, started))
    }

    fun stop() {
        claimed?.set(true)
        claimed = null
        runCatching { server?.stop() }
        server = null
        secret = null
        advertisedHost = null
        boundPort = 0
    }

    private fun route(
        request: BystiHttpRequest,
        encodedKey: String,
        key: ByteArray,
        oneShot: AtomicBoolean,
        onSession: (String, String) -> Unit
    ): BystiHttpResponse {
        val pagePath = "/p/$encodedKey"
        val target = request.path.trimEnd('/').ifEmpty { "/" }
        return when {
            request.method == "GET" && (target == "/link" || target == pagePath) ->
                BystiHttpResponse.html(
                    BystiPairingPage.html(
                        key = encodedKey,
                        targetPath = pagePath,
                        baseUrl = "http://${advertisedHost ?: "127.0.0.1"}:$boundPort"
                    )
                )

            request.method == "POST" && target == pagePath -> {
                val combined = request.formField("payload")?.let(::decodeCombined)
                val auth = combined?.first ?: request.formField("auth")
                val clientId = combined?.second ?: request.formField("clientId")
                accept(auth, clientId, oneShot, onSession)
            }

            request.method == "POST" && target == "/pair" -> {
                val opened = runCatching { BystiPairingCrypto.open(key, request.body) }.getOrNull()
                val parsed = opened?.let(::parseSessionJson)
                accept(parsed?.first, parsed?.second, oneShot, onSession)
            }

            else -> BystiHttpResponse.notFound()
        }
    }

    private fun accept(
        auth: String?,
        clientId: String?,
        oneShot: AtomicBoolean,
        onSession: (String, String) -> Unit
    ): BystiHttpResponse {
        if (auth.isNullOrBlank() || clientId.isNullOrBlank() || !oneShot.compareAndSet(false, true)) {
            return BystiHttpResponse.badRequest()
        }
        onSession(auth, clientId)
        thread(isDaemon = true) {
            Thread.sleep(750)
            stop()
        }
        return BystiHttpResponse.html(
            "<!doctype html><meta charset=utf-8><body style=\"background:#0a0a0c;color:#f5f5f7;font:18px sans-serif;padding:40px\">" +
                "<h1 style=\"color:#ff5c00\">Готово</h1><p>Сессия передана на телевизор. Эту страницу можно закрыть.</p>"
        )
    }

    private fun parseSessionJson(raw: String): Pair<String, String>? = runCatching {
        val json = JSONObject(raw)
        val auth = json.optString("auth").takeIf { it.isNotBlank() } ?: return null
        val clientId = (json.optString("clientId").takeIf { it.isNotBlank() }
            ?: json.optString("_clientId").takeIf { it.isNotBlank() }) ?: return null
        auth to clientId
    }.getOrNull()

    private fun decodeCombined(raw: String): Pair<String, String>? = runCatching {
        val text = String(Base64.decode(raw.trim(), Base64.DEFAULT), Charsets.UTF_8)
        parseSessionJson(text)
    }.getOrNull()

    private fun lanAddress(): String? {
        runCatching {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = manager?.activeNetwork
            val properties = network?.let { manager.getLinkProperties(it) }
            properties?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?.hostAddress
                ?.let { return it }
        }
        runCatching {
            for (iface in NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()) {
                if (!iface.isUp || iface.isLoopback) continue
                for (address in iface.inetAddresses.toList()) {
                    if (address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress) {
                        return address.hostAddress
                    }
                }
            }
        }
        return null
    }
}

internal object BystiPairingPage {
    fun html(key: String, targetPath: String, baseUrl: String): String {
        val target = baseUrl + targetPath
        val script = BOOKMARKLET_JS
            .replace("__TARGET__", target)
            .replace("__KEY__", key)
        val bookmarklet = "javascript:" + URLEncoder.encode(script, "UTF-8").replace("+", "%20")
        return PAGE
            .replace("__BOOKMARKLET__", escapeHtml(bookmarklet))
            .replace("__TARGET_PATH__", targetPath)
            .replace("__KEY__", key)
            .replace("__PAGE_SCRIPT__", PAGE_JS)
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private const val BOOKMARKLET_JS = """(function(){function g(n){var v=null;try{v=localStorage.getItem(n)}catch(e){}if(!v){var m=document.cookie.match(new RegExp('(?:^|;\\s*)'+n+'=([^;]*)'));if(m)v=decodeURIComponent(m[1])}return v}var a=g('auth'),c=g('_clientId');if(!a||!c){alert('Войдите в Boosty и повторите.');return}var t='__TARGET__',k='__KEY__';function kb(){var s=k.replace(/-/g,'+').replace(/_/g,'/');while(s.length%4)s+='=';var r=atob(s),u=new Uint8Array(r.length);for(var i=0;i<r.length;i++)u[i]=r.charCodeAt(i);return u}function b64(s){var r='';for(var i=0;i<s.length;i++)r+=String.fromCharCode(s[i]);return btoa(r)}var iv=crypto.getRandomValues(new Uint8Array(12));var data=new TextEncoder().encode(JSON.stringify({auth:a,clientId:c}));crypto.subtle.importKey('raw',kb(),'AES-GCM',false,['encrypt']).then(function(kk){return crypto.subtle.encrypt({name:'AES-GCM',iv:iv},kk,data)}).then(function(ct){var body=new Uint8Array(12+ct.byteLength);body.set(iv);body.set(new Uint8Array(ct),12);location.href=t+'#sealed='+encodeURIComponent(b64(body))}).catch(function(){alert('Не удалось передать сессию.')})})()"""

    private const val PAGE = """<!doctype html>
<html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="no-referrer"><title>BYSTI TV — вход с телефона</title>
<style>
:root{color-scheme:dark}*{box-sizing:border-box}body{margin:0;padding:28px 18px 48px;background:#0a0a0c;color:#f5f5f7;font:16px/1.55 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif}
main{max-width:680px;margin:auto}.brand{font-size:24px;font-weight:800;color:#ff5c00;margin-bottom:18px}
h1{font-size:30px;line-height:1.2;margin:0 0 12px}h2{font-size:20px;margin:26px 0 10px}
p{color:#a8a8b2;margin:8px 0 14px}.card{background:#141418;border:1px solid #2a2a30;border-radius:18px;padding:20px;margin:16px 0}
ol{padding-left:22px;color:#c9c9d1}li{margin-bottom:10px}b{color:#fff}
textarea{width:100%;min-height:130px;border:1px solid #3a3a42;border-radius:12px;background:#0a0a0c;color:#f5f5f7;padding:12px;font:13px/1.45 ui-monospace,monospace;resize:vertical}
button,a.button{display:block;width:100%;border:0;border-radius:12px;padding:14px 18px;background:#ff5c00;color:#fff;font-weight:800;font-size:16px;text-align:center;text-decoration:none;margin-top:12px}
button.secondary,a.secondary{background:#26262e;color:#f5f5f7;border:1px solid #3a3a42}
#status{margin-top:16px;padding:14px;border-radius:12px;background:#26262e;color:#f5f5f7;white-space:pre-wrap}
#status.ok{background:#14351f;color:#a1edb2}#status.err{background:#3a1b1b;color:#ffb3b3}
details{margin-top:14px}summary{color:#ff7a2e;cursor:pointer;padding:8px 0}
</style></head><body data-target="__TARGET_PATH__" data-key="__KEY__"><main>
<div class="brand">BYSTI TV</div>
<h1>Подключить Boosty к телевизору</h1>
<p>Телефон и телевизор должны быть в одной Wi-Fi сети. Сессия передаётся напрямую на ТВ и никуда не отправляется.</p>
<div class="card">
<h2>Как подключить</h2>
<ol>
<li>Скопируйте код закладки ниже.</li>
<li>В браузере телефона создайте закладку с этим кодом в поле адреса.</li>
<li>Откройте <a href="https://boosty.to/" target="_blank" rel="noopener noreferrer">Boosty</a>, войдите в аккаунт.</li>
<li>Запустите сохранённую закладку на странице Boosty — сессия вернётся сюда и уйдёт на ТВ.</li>
</ol>
<textarea id="bookmark" readonly spellcheck="false" autocapitalize="off">__BOOKMARKLET__</textarea>
<button id="copy" type="button">Скопировать закладку</button>
<a class="button secondary" href="https://boosty.to/" target="_blank" rel="noopener noreferrer">Открыть Boosty</a>
</div>
<details class="card"><summary>Другой способ: вставить сессию вручную</summary>
<p>Вставьте JSON с <code>auth</code> и <code>clientId</code> либо заполните оба поля.</p>
<label>Скопированная сессия</label><textarea id="payload" placeholder="JSON с auth и clientId"></textarea>
<label>auth</label><textarea id="auth" placeholder="auth"></textarea>
<label>clientId</label><textarea id="clientId" placeholder="_clientId" style="min-height:52px"></textarea>
<button id="manual" class="secondary" type="button">Передать сессию</button>
</details>
<div id="status" hidden></div>
</main>
<script>__PAGE_SCRIPT__</script></body></html>"""

    private const val PAGE_JS = """(function(){
var target=document.body.getAttribute('data-target'),key=document.body.getAttribute('data-key');
var status=document.getElementById('status');
function say(t,kind){status.hidden=false;status.textContent=t;status.className=kind||''}
function keyBytes(){var s=key.replace(/-/g,'+').replace(/_/g,'/');while(s.length%4)s+='=';var r=atob(s),u=new Uint8Array(r.length);for(var i=0;i<r.length;i++)u[i]=r.charCodeAt(i);return u}
function toB64(bytes){var s='';for(var i=0;i<bytes.length;i++)s+=String.fromCharCode(bytes[i]);return btoa(s)}
async function send(a,c){var iv=crypto.getRandomValues(new Uint8Array(12));var data=new TextEncoder().encode(JSON.stringify({auth:a,clientId:c}));var k=await crypto.subtle.importKey('raw',keyBytes(),'AES-GCM',false,['encrypt']);var ct=await crypto.subtle.encrypt({name:'AES-GCM',iv:iv},k,data);var body=new Uint8Array(12+ct.byteLength);body.set(iv);body.set(new Uint8Array(ct),12);var r=await fetch('/pair',{method:'POST',credentials:'omit',headers:{'Content-Type':'text/plain'},body:toB64(body)});if(!r.ok)throw new Error('rejected');say('Готово! Сессия передана на телевизор. Страницу можно закрыть.','ok')}
var h=location.hash;if(h.indexOf('#sealed=')===0){history.replaceState(null,'',location.pathname);fetch('/pair',{method:'POST',credentials:'omit',headers:{'Content-Type':'text/plain'},body:decodeURIComponent(h.slice(8))}).then(function(r){if(!r.ok)throw 0;say('Готово! Сессия передана на телевизор. Страницу можно закрыть.','ok')}).catch(function(){say('ТВ не принял сессию. Убедитесь, что экран подключения открыт, и повторите.','err')})}
document.getElementById('copy').addEventListener('click',function(){var t=document.getElementById('bookmark');t.focus();t.select();if(navigator.clipboard){navigator.clipboard.writeText(t.value).then(function(){say('Код закладки скопирован.','ok')},function(){say('Текст выделен — скопируйте вручную.')})}else{say('Текст выделен — скопируйте вручную.')}})
document.getElementById('manual').addEventListener('click',function(){var p=document.getElementById('payload').value.trim(),a=document.getElementById('auth').value.trim(),c=document.getElementById('clientId').value.trim();if(p){try{var o=JSON.parse(p);a=o.auth||a;c=o.clientId||o._clientId||c}catch(e){say('Не удалось прочитать JSON.','err');return}}if(!a||!c){say('Нужны auth и clientId.','err');return}var body='payload='+encodeURIComponent(btoa(JSON.stringify({auth:a,clientId:c})));fetch(target,{method:'POST',credentials:'omit',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:body}).then(function(r){if(!r.ok)throw 0;say('Готово! Сессия передана на телевизор. Страницу можно закрыть.','ok')}).catch(function(){say('ТВ не принял сессию.','err')})})
})()"""
}
