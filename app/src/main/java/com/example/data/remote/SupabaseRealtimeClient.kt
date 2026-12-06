package com.example.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight Supabase Realtime Phoenix WebSocket client.
 * Subscribes to postgres_changes on subscriptions, profiles, shops, and subscription_history
 * so status transitions (pending -> active, active -> blocked/expired, expired -> active, etc.)
 * appear in real time without app reinstallation.
 */
class SupabaseRealtimeClient(
    private val tables: List<String> = listOf("subscriptions", "profiles", "shops"),
    private val filterUserId: String? = null,
    private val onDatabaseChange: () -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    private val refCounter = AtomicInteger(1)
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var isStarted = false
    private var lastUrl = ""
    private var lastKey = ""
    private var lastToken = ""

    fun start(supabaseUrl: String, publishableKey: String, accessToken: String) {
        if (supabaseUrl.isBlank() || publishableKey.isBlank() || accessToken.isBlank()) return
        if (isStarted && lastUrl == supabaseUrl && lastToken == accessToken) return
        stop()

        isStarted = true
        lastUrl = supabaseUrl
        lastKey = publishableKey
        lastToken = accessToken

        val wsBase = supabaseUrl
            .trimEnd('/')
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val wsUrl = "$wsBase/realtime/v1/websocket?apikey=$publishableKey&vsn=1.0.0"

        val request = Request.Builder().url(wsUrl).build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                val topic = "realtime:hisabkhata_${System.currentTimeMillis()}"
                val changesArray = JSONArray()
                for (table in tables) {
                    val cfg = JSONObject().apply {
                        put("event", "*")
                        put("schema", "public")
                        put("table", table)
                        if (!filterUserId.isNullOrBlank() && table == "subscriptions") {
                            put("filter", "user_id=eq.$filterUserId")
                        }
                    }
                    changesArray.put(cfg)
                }

                val joinPayload = JSONObject().apply {
                    put("config", JSONObject().apply {
                        put("broadcast", JSONObject().put("self", false))
                        put("presence", JSONObject().put("key", ""))
                        put("postgres_changes", changesArray)
                    })
                    put("access_token", accessToken)
                }

                val joinMsg = JSONArray().apply {
                    put(refCounter.getAndIncrement().toString())
                    put(refCounter.getAndIncrement().toString())
                    put(topic)
                    put("phx_join")
                    put(joinPayload)
                }
                ws.send(joinMsg.toString())

                heartbeatJob?.cancel()
                heartbeatJob = scope.launch {
                    while (isStarted) {
                        delay(25_000L)
                        val hb = JSONArray().apply {
                            put(JSONObject.NULL)
                            put(refCounter.getAndIncrement().toString())
                            put("phoenix")
                            put("heartbeat")
                            put(JSONObject())
                        }
                        ws.send(hb.toString())
                    }
                }
            }

            override fun onMessage(ws: WebSocket, text: String) {
                if (text.contains("postgres_changes")) {
                    onDatabaseChange()
                }
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                heartbeatJob?.cancel()
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                heartbeatJob?.cancel()
                if (isStarted) {
                    scope.launch {
                        delay(8_000L)
                        if (isStarted) {
                            val u = lastUrl
                            val k = lastKey
                            val tk = lastToken
                            isStarted = false
                            start(u, k, tk)
                        }
                    }
                }
            }
        })
    }

    fun stop() {
        isStarted = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        runCatching { webSocket?.close(1000, "closed") }
        webSocket = null
    }
}
