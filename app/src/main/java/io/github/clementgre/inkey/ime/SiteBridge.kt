package io.github.clementgre.inkey.ime

import android.content.Context
import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Receives the current web site from the Inkey Firefox extension.
 *
 * The keyboard can't see which page Firefox shows, so the extension posts the tab's host name
 * to a tiny HTTP server bound to 127.0.0.1 only: never reachable from the network. Each request
 * must carry the pairing token shown in Inkey's settings. Only host names are accepted.
 */
class SiteBridge(private val context: Context) {
    @Volatile private var host: String? = null
    @Volatile private var receivedAt = 0L
    @Volatile private var server: ServerSocket? = null

    val isRunning: Boolean get() = server != null

    /** The last host the extension reported, if it came within [maxAgeMs]. */
    fun recentHost(maxAgeMs: Long = 30 * 60_000L): String? =
        host?.takeIf { SystemClock.elapsedRealtime() - receivedAt < maxAgeMs }

    fun start() {
        if (server != null) return
        val socket = runCatching { ServerSocket(PORT, 8, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))) }
            .onFailure { Log.w(TAG, "Can't listen on 127.0.0.1:$PORT", it) }
            .getOrNull() ?: return
        server = socket
        thread(name = "inkey-site-bridge", isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching { client.use { handle(it) } }.onFailure { Log.w(TAG, "Bad request", it) }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun handle(client: Socket) {
        client.soTimeout = 2000
        val input = BufferedInputStream(client.getInputStream())
        val requestLine = readLine(input) ?: return
        val headers = generateSequence { readLine(input)?.takeIf { it.isNotEmpty() } }
            .mapNotNull { line -> line.indexOf(':').takeIf { it > 0 }?.let { line.substring(0, it).trim().lowercase() to line.substring(it + 1).trim() } }
            .toMap()
        val (method, path) = requestLine.split(' ').let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY) ?: 0
        val body = ByteArray(length).also { var read = 0; while (read < length) { val n = input.read(it, read, length - read); if (n < 0) break; read += n } }

        val status = when {
            method == "OPTIONS" -> 204
            headers["x-inkey-token"] != tokenOf(context) -> 401
            method == "GET" && path == "/ping" -> 204
            method == "POST" && path == "/site" -> {
                val reported = runCatching { JSONObject(String(body)).optString("host") }.getOrNull()?.lowercase()
                if (reported == null || !HOST.matches(reported)) 400 else {
                    host = reported
                    receivedAt = SystemClock.elapsedRealtime()
                    204
                }
            }
            else -> 404
        }
        val reason = mapOf(204 to "No Content", 400 to "Bad Request", 401 to "Unauthorized", 404 to "Not Found")[status]
        client.getOutputStream().write(
            ("HTTP/1.1 $status $reason\r\nContent-Length: 0\r\nConnection: close\r\n" +
                "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: Content-Type, X-Inkey-Token\r\n" +
                "Access-Control-Allow-Methods: GET, POST\r\n\r\n").toByteArray()
        )
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 8192) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
        return null
    }

    companion object {
        const val PORT = 47821
        private const val TAG = "InkeySiteBridge"
        private const val MAX_BODY = 1024
        private val HOST = Regex("^[a-z0-9.-]{1,253}$")
        private const val PREFS = "inkey_bridge"

        /** The pairing token to paste into the extension's options; created on first use. */
        fun tokenOf(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.getString("token", null)?.let { return it }
            return newToken(context)
        }

        fun newToken(context: Context): String {
            val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
            val random = SecureRandom()
            val token = (1..20).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("token", token).apply()
            return token
        }
    }
}
