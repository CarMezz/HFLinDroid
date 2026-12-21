package io.hflindroid.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

class QmpClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var socket: Socket? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null

    val isConnected: Boolean
        get() = socket?.isConnected == true && socket?.isClosed == false

    suspend fun connect(host: String, port: Int, timeoutMs: Int = 2500): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                close()
                val s = Socket()
                s.connect(InetSocketAddress(host, port), timeoutMs)
                s.soTimeout = 5000
                s.tcpNoDelay = true
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                val w = BufferedWriter(OutputStreamWriter(s.getOutputStream()))
                val greeting = r.readLine() ?: error("Empty QMP greeting")
                socket = s
                reader = r
                writer = w
                executeRaw("""{"execute":"qmp_capabilities"}""")
                greeting
            }
        }

    suspend fun execute(command: String, arguments: JsonObject? = null): Result<String> =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val payload = buildJsonObject {
                        put("execute", command)
                        if (arguments != null) put("arguments", arguments)
                    }
                    executeRaw(payload.toString())
                }
            }
        }

    private fun executeRaw(rawJson: String): String {
        val w = writer ?: error("QMP not connected")
        val r = reader ?: error("QMP not connected")
        w.write(rawJson)
        w.write("\r\n")
        w.flush()
        // Skip asynchronous event lines until return/error response arrives
        repeat(24) {
            val line = r.readLine() ?: error("QMP socket closed")
            val obj = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull()
            if (obj != null && (obj.containsKey("return") || obj.containsKey("error"))) {
                return line
            }
        }
        error("QMP response timeout")
    }

    suspend fun systemPowerDown() = execute("system_powerdown")
    suspend fun systemReset() = execute("system_reset")
    suspend fun pause() = execute("stop")
    suspend fun resume() = execute("cont")
    suspend fun quit() = execute("quit")

    suspend fun sendKeys(qmpNames: List<String>, holdTimeMs: Int = 60): Result<String> {
        val args = buildJsonObject {
            put("keys", buildJsonArray {
                qmpNames.forEach { keyName ->
                    add(buildJsonObject {
                        put("type", "qcode")
                        put("data", keyName)
                    })
                }
            })
            put("hold-time", holdTimeMs)
        }
        return execute("send-key", args)
    }

    suspend fun hmp(commandLine: String): Result<String> {
        val args = buildJsonObject {
            put("command-line", commandLine)
        }
        return execute("human-monitor-command", args).map { raw ->
            runCatching {
                val obj = json.parseToJsonElement(raw).jsonObject
                obj["return"]?.jsonPrimitive?.content ?: raw
            }.getOrDefault(raw)
        }
    }

    suspend fun saveSnapshot(tag: String) = hmp("savevm $tag")
    suspend fun loadSnapshot(tag: String) = hmp("loadvm $tag")
    suspend fun deleteSnapshot(tag: String) = hmp("delvm $tag")
    suspend fun listSnapshots() = hmp("info snapshots")
    suspend fun ejectCdrom() = hmp("eject -f cdrom0")
    suspend fun changeCdrom(isoPath: String) = hmp("change cdrom0 \"$isoPath\"")

    fun close() {
        runCatching { socket?.close() }
        socket = null
        reader = null
        writer = null
    }
}
