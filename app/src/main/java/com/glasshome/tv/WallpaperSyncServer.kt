package com.glasshome.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

object WallpaperSyncServer {
    const val PORT = 8787
    const val ACTION_WALLPAPER_UPDATED = "com.glasshome.tv.WALLPAPER_UPDATED"
    private const val MAX_UPLOAD_BYTES = 15 * 1024 * 1024 // 15 MB cap for 2 GB RAM TV
    private const val TAG = "WallpaperSync"

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var workerThread: Thread? = null

    fun isRunning(): Boolean = running.get()

    fun getServerUrl(context: Context): String {
        val ip = getLocalIpAddress()
        return if (ip != null) "http://$ip:$PORT" else "http://<TV_IP>:$PORT"
    }

    fun getLocalIpAddress(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                for (addr in addrs) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val name = iface.name.lowercase()
                        if (name.startsWith("wlan") || name.startsWith("eth")) {
                            return ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun start(context: Context) {
        if (running.get()) return
        val appContext = context.applicationContext
        running.set(true)
        workerThread = Thread({
            try {
                val socket = ServerSocket(PORT)
                serverSocket = socket
                while (running.get()) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    Thread({ handleClient(appContext, client) }, "WallpaperSyncClient").apply {
                        isDaemon = true
                        start()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Server stopped: ${e.message}")
            } finally {
                running.set(false)
                try { serverSocket?.close() } catch (_: Exception) {}
                serverSocket = null
            }
        }, "WallpaperSyncServer").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        workerThread = null
    }

    private fun handleClient(context: Context, socket: Socket) {
        socket.use { s ->
            s.soTimeout = 15_000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()

            val headerBytes = readUntilHeadersEnd(input) ?: return
            val headerText = String(headerBytes, StandardCharsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull()?.split(" ") ?: return
            if (requestLine.size < 2) return

            val method = requestLine[0].uppercase()
            val path = requestLine[1].substringBefore("?")
            val headers = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val idx = lines[i].indexOf(':')
                if (idx > 0) {
                    val k = lines[i].substring(0, idx).trim().lowercase()
                    val v = lines[i].substring(idx + 1).trim()
                    headers[k] = v
                }
            }

            when {
                method == "GET" && (path == "/" || path == "/index.html") -> {
                    sendResponse(out, 200, "text/html; charset=utf-8", buildUploadPageHtml().toByteArray(StandardCharsets.UTF_8))
                }
                method == "GET" && path == "/health" -> {
                    sendResponse(out, 200, "text/plain; charset=utf-8", "OK".toByteArray(StandardCharsets.UTF_8))
                }
                method == "POST" && path == "/upload" -> {
                    val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                    if (contentLength <= 0 || contentLength > MAX_UPLOAD_BYTES) {
                        sendResponse(out, 413, "text/plain; charset=utf-8", "Image must be between 1 byte and 15 MB.".toByteArray(StandardCharsets.UTF_8))
                        return
                    }
                    val body = readExactBytes(input, contentLength)
                    val contentType = headers["content-type"].orEmpty()
                    val imageBytes = if (contentType.contains("multipart/form-data", ignoreCase = true)) {
                        val boundary = contentType.substringAfter("boundary=", "").substringBefore(";").trim().removeSurrounding("\"")
                        extractMultipartImage(body, boundary)
                    } else {
                        body
                    }

                    if (imageBytes == null || imageBytes.size < 128) {
                        sendResponse(out, 400, "text/plain; charset=utf-8", "Could not read image data.".toByteArray(StandardCharsets.UTF_8))
                        return
                    }

                    val target = File(context.filesDir, "phone_wallpaper.jpg")
                    FileOutputStream(target).use { fos ->
                        fos.write(imageBytes)
                        fos.flush()
                    }
                    Prefs.init(context)
                    Prefs.wallpaperUri = Uri.fromFile(target).toString()
                    WallpaperBlurCache.invalidate(context)

                    context.sendBroadcast(Intent(ACTION_WALLPAPER_UPDATED).setPackage(context.packageName))
                    sendResponse(out, 200, "text/html; charset=utf-8", buildSuccessHtml().toByteArray(StandardCharsets.UTF_8))
                }
                else -> {
                    sendResponse(out, 404, "text/plain; charset=utf-8", "Not found".toByteArray(StandardCharsets.UTF_8))
                }
            }
        }
    }

    private fun readUntilHeadersEnd(input: BufferedInputStream): ByteArray? {
        val baos = ByteArrayOutputStream()
        var matched = 0
        val target = byteArrayOf(13, 10, 13, 10)
        while (baos.size() < 16_384) {
            val b = input.read()
            if (b == -1) return null
            baos.write(b)
            matched = if (b.toByte() == target[matched]) matched + 1 else if (b == 13) 1 else 0
            if (matched == 4) return baos.toByteArray()
        }
        return null
    }

    private fun readExactBytes(input: BufferedInputStream, total: Int): ByteArray {
        val out = ByteArray(total)
        var offset = 0
        while (offset < total) {
            val n = input.read(out, offset, total - offset)
            if (n <= 0) break
            offset += n
        }
        return if (offset == total) out else out.copyOf(offset)
    }

    private fun extractMultipartImage(body: ByteArray, boundary: String): ByteArray? {
        if (boundary.isBlank()) return null
        val marker = ("--" + boundary).toByteArray(StandardCharsets.ISO_8859_1)
        val headerSep = byteArrayOf(13, 10, 13, 10)

        var pos = indexOf(body, marker, 0)
        while (pos >= 0) {
            val partStart = pos + marker.size
            if (partStart + 2 <= body.size && body[partStart] == '-'.code.toByte() && body[partStart + 1] == '-'.code.toByte()) {
                break
            }
            val headersEnd = indexOf(body, headerSep, partStart)
            if (headersEnd < 0) break
            val headerStr = String(body, partStart, headersEnd - partStart, StandardCharsets.ISO_8859_1)
            val dataStart = headersEnd + 4
            val nextBoundary = indexOf(body, marker, dataStart)
            if (nextBoundary < 0) break

            if (headerStr.contains("filename=", ignoreCase = true) || headerStr.contains("image/", ignoreCase = true)) {
                var dataEnd = nextBoundary
                if (dataEnd >= 2 && body[dataEnd - 2] == 13.toByte() && body[dataEnd - 1] == 10.toByte()) {
                    dataEnd -= 2
                }
                if (dataEnd > dataStart) {
                    return body.copyOfRange(dataStart, dataEnd)
                }
            }
            pos = nextBoundary
        }
        return null
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, fromIndex: Int): Int {
        outer@ for (i in fromIndex..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun sendResponse(out: java.io.OutputStream, code: Int, contentType: String, body: ByteArray) {
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            413 -> "Payload Too Large"
            else -> "Not Found"
        }
        val headers = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    private fun buildUploadPageHtml(): String = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>GlassHome TV Wallpaper</title>
          <style>
            body { margin:0; font-family:system-ui,-apple-system,sans-serif; background:#0b0e14; color:#f1f5f9; display:flex; min-height:100vh; align-items:center; justify-content:center; padding:20px; }
            .card { width:100%; max-width:380px; background:#141923; border:1px solid rgba(255,255,255,0.14); border-radius:20px; padding:24px; }
            h1 { margin:0 0 6px; font-size:20px; }
            p { margin:0 0 18px; font-size:13px; color:#94a3b8; line-height:1.5; }
            input[type=file] { width:100%; padding:12px; border-radius:12px; border:1px dashed rgba(255,255,255,0.28); background:#0b0e14; color:#e2e8f0; box-sizing:border-box; margin-bottom:14px; }
            button { width:100%; padding:13px; border:none; border-radius:12px; background:#ffffff; color:#0b0e14; font-weight:700; font-size:14px; cursor:pointer; }
            .note { margin-top:12px; font-size:11px; color:#64748b; text-align:center; }
          </style>
        </head>
        <body>
          <div class="card">
            <h1>GlassHome TV</h1>
            <p>ফোন থেকে ১৬:৯ ছবি বেছে নিয়ে সরাসরি টিভির ওয়ালপেপারে পাঠান। (Local Wi-Fi only)</p>
            <form method="POST" action="/upload" enctype="multipart/form-data">
              <input type="file" name="wallpaper" accept="image/*" required />
              <button type="submit">Send to TV Wallpaper</button>
            </form>
            <div class="note">No cloud · Stays completely on your home Wi-Fi</div>
          </div>
        </body>
        </html>
    """.trimIndent()

    private fun buildSuccessHtml(): String = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>Wallpaper Updated</title>
          <style>
            body { margin:0; font-family:system-ui,-apple-system,sans-serif; background:#0b0e14; color:#f1f5f9; display:flex; min-height:100vh; align-items:center; justify-content:center; padding:20px; text-align:center; }
            .card { width:100%; max-width:360px; background:#141923; border:1px solid rgba(92,194,140,0.45); border-radius:20px; padding:24px; }
            a { display:inline-block; margin-top:14px; padding:10px 18px; border-radius:10px; background:#ffffff; color:#0b0e14; text-decoration:none; font-weight:600; font-size:13px; }
          </style>
        </head>
        <body>
          <div class="card">
            <h2 style="margin:0 0 8px;">Wallpaper Sent!</h2>
            <p style="margin:0; font-size:13px; color:#cbd5e1;">টিভির হোম স্ক্রিন সাথে সাথে আপডেট হয়েছে।</p>
            <a href="/">Send another</a>
          </div>
        </body>
        </html>
    """.trimIndent()
}
