package com.example.server

import com.example.audio.AudioCryptoUtil
import com.example.data.AudioSegmentEntity
import com.example.data.LifeEventEntity
import com.example.data.LocationTrailEntity
import com.example.data.RecordingRepository
import com.example.data.SpeakerProfileEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

data class LanServerState(
    val isRunning: Boolean = false,
    val serverUrl: String = "",
    val port: Int = 8765,
    val servedRequests: Int = 0,
    val errorMessage: String? = null
)

/**
 * Lightweight local Wi-Fi HTTP/1.1 server so Daytrace can interoperate with desktop tools
 * (Obsidian, local Whisper, Ollama, custom AI agents) over LAN.
 */
class LanSyncServer(private val repository: RecordingRepository) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _state = MutableStateFlow(LanServerState())
    val state: StateFlow<LanServerState> = _state.asStateFlow()

    fun toggle(port: Int = 8765) {
        if (_state.value.isRunning) stop() else start(port)
    }

    fun start(port: Int = 8765) {
        stop()
        val ip = findLocalIpv4Address() ?: "127.0.0.1"
        try {
            val ss = ServerSocket(port)
            serverSocket = ss
            val url = "http://$ip:$port"
            _state.value = LanServerState(
                isRunning = true,
                serverUrl = url,
                port = port,
                servedRequests = 0,
                errorMessage = null
            )
            acceptJob = scope.launch {
                while (isActive && !ss.isClosed) {
                    try {
                        val client = ss.accept()
                        launch { handleClient(client) }
                    } catch (_: Exception) {
                        if (ss.isClosed) break
                    }
                }
            }
        } catch (e: Exception) {
            _state.value = LanServerState(
                isRunning = false,
                port = port,
                errorMessage = "Failed to bind port $port: ${e.localizedMessage ?: "in use"}"
            )
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        _state.update { it.copy(isRunning = false, serverUrl = "", errorMessage = null) }
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 8000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0)?.uppercase() ?: "GET"
            val path = parts.getOrNull(1) ?: "/"

            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            val requestBody = if (method == "POST" && contentLength in 1..2_000_000) {
                val chars = CharArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = reader.read(chars, readTotal, contentLength - readTotal)
                    if (n == -1) break
                    readTotal += n
                }
                String(chars, 0, readTotal)
            } else ""

            _state.update { it.copy(servedRequests = it.servedRequests + 1) }
            val out = s.getOutputStream()

            when {
                method == "POST" && path.startsWith("/api/segments/") && path.endsWith("/whisperx") -> {
                    val idStr = path.removePrefix("/api/segments/").removeSuffix("/whisperx").trim('/')
                    val segId = idStr.toLongOrNull()
                    if (segId != null && requestBody.isNotBlank()) {
                        val ok = repository.applyWhisperXDiarizationJson(segId, requestBody)
                        if (ok) {
                            writeTextResponse(out, 200, "application/json; charset=utf-8", "{\"ok\":true,\"segmentId\":$segId}")
                        } else {
                            writeTextResponse(out, 400, "application/json; charset=utf-8", "{\"ok\":false,\"error\":\"Invalid segment or WhisperX JSON\"}")
                        }
                    } else {
                        writeTextResponse(out, 400, "application/json; charset=utf-8", "{\"ok\":false,\"error\":\"Missing segment ID or JSON body\"}")
                    }
                }
                path == "/" || path == "/index.html" -> {
                    val segments = repository.getAllSegmentsSnapshot()
                    val events = repository.getAllLifeEventsSnapshot()
                    val trails = repository.getAllLocationTrailsSnapshot()
                    val speakers = repository.getAllSpeakerProfilesSnapshot()
                    writeTextResponse(out, 200, "text/html; charset=utf-8", renderDashboardHtml(segments, events, trails, speakers))
                }
                path == "/api/context.json" || path == "/api/manifest.json" -> {
                    val segments = repository.getAllSegmentsSnapshot()
                    val events = repository.getAllLifeEventsSnapshot()
                    val trails = repository.getAllLocationTrailsSnapshot()
                    val speakers = repository.getAllSpeakerProfilesSnapshot()
                    writeTextResponse(out, 200, "application/json; charset=utf-8", renderContextJson(segments, events, trails, speakers))
                }
                path.startsWith("/download/") -> {
                    val id = path.removePrefix("/download/").substringBefore("?").toLongOrNull()
                    val seg = if (id != null) repository.getSegmentById(id) else null
                    val file = seg?.let { File(it.filePath) }
                    if (seg != null && file != null && file.exists()) {
                        writeFileResponse(out, file)
                    } else {
                        writeTextResponse(out, 404, "text/plain; charset=utf-8", "Audio not found")
                    }
                }
                else -> writeTextResponse(out, 404, "text/plain; charset=utf-8", "Not Found")
            }
        }
    }

    private fun writeTextResponse(out: OutputStream, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusText = if (status == 200) "OK" else "Not Found"
        val header = "HTTP/1.1 $status $statusText\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun writeFileResponse(out: OutputStream, file: File) {
        val ext = file.extension.ifBlank { "m4a" }
        val safeName = "daytrace_${file.nameWithoutExtension}.$ext"
        val header = "HTTP/1.1 200 OK\r\nContent-Type: audio/mp4\r\nContent-Disposition: attachment; filename=\"$safeName\"\r\nContent-Length: ${file.length()}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16384)
            var n = fis.read(buf)
            while (n != -1) {
                out.write(buf, 0, n)
                n = fis.read(buf)
            }
        }
        out.flush()
    }

    private fun renderDashboardHtml(
        segments: List<AudioSegmentEntity>,
        events: List<LifeEventEntity>,
        trails: List<LocationTrailEntity>,
        speakers: List<SpeakerProfileEntity>
    ): String {
        val rows = segments.joinToString("\n") { s ->
            val badge = if (s.isSealed) "<span class='badge gold'>Pinned</span>" else "<span class='badge'>${escapeHtml(s.sourceType)}</span>"
            """
            <tr>
              <td>${escapeHtml(s.displayName)}<br/><small class="mono">${AudioCryptoUtil.formatDateTimeLocal(s.startTimeMs)}</small></td>
              <td>$badge</td>
              <td>${escapeHtml(s.placeName.ifBlank { "-" })}</td>
              <td>${escapeHtml(s.peopleMet.ifBlank { "-" })}</td>
              <td class="mono">${AudioCryptoUtil.formatDuration(s.durationMs)}</td>
              <td><a class="btn" href="/download/${s.id}">Download</a></td>
            </tr>
            """.trimIndent()
        }
        return """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <title>Daytrace Local Context &amp; WhisperX API</title>
          <style>
            body { background:#0b0f17; color:#f4f6fa; font-family:system-ui,sans-serif; margin:32px auto; max-width:980px; padding:0 16px; }
            h1 { color:#818cf8; margin-bottom:4px; }
            .sub { color:#9ba7ba; margin-bottom:24px; }
            table { width:100%; border-collapse:collapse; background:#131924; border-radius:12px; overflow:hidden; }
            th, td { padding:12px 14px; text-align:left; border-bottom:1px solid #253042; font-size:14px; }
            th { background:#1c2433; color:#9ba7ba; }
            .mono { font-family:monospace; color:#9ba7ba; }
            .badge { padding:3px 8px; border-radius:6px; background:#253042; font-size:12px; }
            .gold { background:#3a2909; color:#fbbf24; }
            .btn { display:inline-block; padding:6px 12px; background:#14b8a6; color:#00201e; text-decoration:none; border-radius:6px; font-weight:600; }
          </style>
        </head>
        <body>
          <h1>Daytrace · Local Context &amp; WhisperX Bridge</h1>
          <p class="sub">${segments.size} audio memories · ${speakers.size} voiceprint IDs · ${trails.size} GPS waypoints · ${events.size} check-ins<br/>
          Pull JSON: <a style="color:#38bdf8" href="/api/context.json">/api/context.json</a> · Push WhisperX diarization: <code class="mono">POST /api/segments/{id}/whisperx</code></p>
          <table>
            <thead><tr><th>Memory / Time</th><th>Type</th><th>Place</th><th>People</th><th>Duration</th><th>Audio</th></tr></thead>
            <tbody>${rows.ifBlank { "<tr><td colspan='6'>No local voice memories yet</td></tr>" }}</tbody>
          </table>
        </body>
        </html>
        """.trimIndent()
    }

    private fun renderContextJson(
        segments: List<AudioSegmentEntity>,
        events: List<LifeEventEntity>,
        trails: List<LocationTrailEntity>,
        speakers: List<SpeakerProfileEntity>
    ): String {
        val segJson = segments.joinToString(",\n") { s ->
            """
            {
              "id": ${s.id},
              "displayName": "${escapeJson(s.displayName)}",
              "sourceType": "${escapeJson(s.sourceType)}",
              "isPinned": ${s.isSealed},
              "placeName": "${escapeJson(s.placeName)}",
              "peopleMet": "${escapeJson(s.peopleMet)}",
              "speakerIds": "${escapeJson(s.speakerIdsCsv)}",
              "startTimeMs": ${s.startTimeMs},
              "durationMs": ${s.durationMs},
              "vadSpeechRatio": ${s.vadSpeechRatio},
              "aiSummary": "${escapeJson(s.aiSummary)}",
              "customerInsights": "${escapeJson(s.customerInsights)}",
              "followUpPlan": "${escapeJson(s.followUpPlan)}",
              "actionItems": "${escapeJson(s.actionItems)}",
              "transcript": "${escapeJson(s.transcript)}",
              "downloadPath": "/download/${s.id}",
              "whisperxPostPath": "/api/segments/${s.id}/whisperx"
            }
            """.trimIndent()
        }
        val spkJson = speakers.joinToString(",\n") { p ->
            """
            {
              "id": ${p.id},
              "voiceprintId": "${escapeJson(p.voiceprintId)}",
              "displayName": "${escapeJson(p.displayName)}",
              "roleTag": "${escapeJson(p.roleTag)}",
              "traitsAndHobbies": "${escapeJson(p.traitsAndHobbies)}",
              "nextFollowUp": "${escapeJson(p.nextFollowUp)}",
              "acousticSignature": "${escapeJson(p.acousticSignature)}",
              "encounterCount": ${p.encounterCount},
              "lastSeenMs": ${p.lastSeenMs}
            }
            """.trimIndent()
        }
        val evJson = events.joinToString(",\n") { e ->
            """
            {
              "id": ${e.id},
              "timestampMs": ${e.timestampMs},
              "eventType": "${escapeJson(e.eventType)}",
              "title": "${escapeJson(e.title)}",
              "placeName": "${escapeJson(e.placeName)}",
              "peopleMet": "${escapeJson(e.peopleMet)}",
              "energyLevel": ${e.energyLevel ?: "null"},
              "stepsSnapshot": ${e.stepsSnapshot ?: "null"},
              "detail": "${escapeJson(e.detail)}"
            }
            """.trimIndent()
        }
        val trailJson = trails.joinToString(",\n") { t ->
            """
            {
              "id": ${t.id},
              "timestampMs": ${t.timestampMs},
              "latitude": ${t.latitude},
              "longitude": ${t.longitude},
              "accuracyMeters": ${t.accuracyMeters},
              "placeName": "${escapeJson(t.placeName)}",
              "source": "${escapeJson(t.source)}"
            }
            """.trimIndent()
        }
        return "{\n  \"app\": \"Daytrace\",\n  \"speakerProfiles\": [\n$spkJson\n  ],\n  \"segments\": [\n$segJson\n  ],\n  \"locationTrails\": [\n$trailJson\n  ],\n  \"lifeEvents\": [\n$evJson\n  ]\n}"
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun escapeJson(text: String): String = text
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "")

    private fun findLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress
                        if (ip != null && (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172."))) {
                            return ip
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
