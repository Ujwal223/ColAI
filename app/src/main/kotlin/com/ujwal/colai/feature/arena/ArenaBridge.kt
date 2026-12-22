package com.ujwal.colai.feature.arena

import android.util.Log
import com.ujwal.colai.core.engine.GeckoRuntimeManager
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates two-way native messaging between Kotlin [ArenaViewModel] and
 * the `arena@colai.local` content script running inside each [GeckoSession].
 */
class ArenaSessionBridge(
    private val onBridgeEvent: (sessionId: String, event: BridgeEvent) -> Unit
) {
    sealed interface BridgeEvent {
        data class Response(
            val requestId: String,
            val text: String,
            val isStreaming: Boolean,
            val status: ArenaColumnStatus,
            val actions: List<ArenaAction> = emptyList()
        ) : BridgeEvent

        data class Status(
            val requestId: String,
            val status: ArenaColumnStatus,
            val error: String?,
            val reason: String? = null
        ) : BridgeEvent
    }

    companion object {
        private const val TAG = "ArenaSessionBridge"
        private const val NATIVE_APP_ID = "colai_arena"
    }

    private val ports = ConcurrentHashMap<String, WebExtension.Port>()
    private val pendingCommands = ConcurrentHashMap<String, JSONObject>()

    fun hasPort(sessionId: String): Boolean = ports.containsKey(sessionId)

    fun attachToSession(
        sessionId: String,
        geckoSession: GeckoSession,
        onAttached: () -> Unit = {}
    ) {
        GeckoRuntimeManager.withArenaExtension { extension ->
            val delegate = object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    Log.d(TAG, "Arena port connected for sessionId=$sessionId")
                    ports[sessionId] = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, port: WebExtension.Port) {
                            handleIncomingMessage(sessionId, message)
                        }

                        override fun onDisconnect(port: WebExtension.Port) {
                            Log.d(TAG, "Arena port disconnected for sessionId=$sessionId")
                            ports.remove(sessionId, port)
                        }
                    })

                    // Explicitly authorize this content script instance as an AI Arena session
                    safePost(sessionId, port, JSONObject().apply { put("type", "ARENA_INIT") })

                    // Flush any prompt queued while the page/content script was still loading
                    pendingCommands.remove(sessionId)?.let { queued ->
                        safePost(sessionId, port, queued)
                    }
                }

                override fun onMessage(
                    nativeApp: String,
                    message: Any,
                    sender: WebExtension.MessageSender
                ): GeckoResult<Any>? {
                    handleIncomingMessage(sessionId, message)
                    return null
                }
            }

            try {
                geckoSession.webExtensionController.setMessageDelegate(extension, delegate, NATIVE_APP_ID)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to attach Arena message delegate for sessionId=$sessionId", e)
            }
            onAttached()
        }
    }

    fun sendPrompt(sessionId: String, requestId: String, prompt: String) {
        val payload = JSONObject().apply {
            put("type", "ARENA_PROMPT")
            put("requestId", requestId)
            put("prompt", prompt)
        }
        sendOrQueue(sessionId, payload)
    }

    fun triggerAction(sessionId: String, requestId: String, actionId: String, prompt: String) {
        val payload = JSONObject().apply {
            put("type", "ARENA_TRIGGER_ACTION")
            put("requestId", requestId)
            put("actionId", actionId)
            put("prompt", prompt)
        }
        sendOrQueue(sessionId, payload)
    }

    fun stopGeneration(sessionId: String) {
        pendingCommands.remove(sessionId)
        val port = ports[sessionId] ?: return
        val payload = JSONObject().apply {
            put("type", "ARENA_STOP")
        }
        safePost(sessionId, port, payload)
    }

    fun startNewChat(sessionId: String) {
        pendingCommands.remove(sessionId)
        val port = ports[sessionId] ?: return
        val payload = JSONObject().apply {
            put("type", "ARENA_NEW_CHAT")
        }
        safePost(sessionId, port, payload)
    }

    fun ping(sessionId: String, requestId: String) {
        val port = ports[sessionId] ?: return
        val payload = JSONObject().apply {
            put("type", "ARENA_PING")
            put("requestId", requestId)
        }
        safePost(sessionId, port, payload)
    }

    fun detachAll() {
        ports.values.forEach { port ->
            try {
                port.disconnect()
            } catch (_: Exception) {}
        }
        ports.clear()
        pendingCommands.clear()
    }

    private fun sendOrQueue(sessionId: String, payload: JSONObject) {
        val port = ports[sessionId]
        if (port != null) {
            if (!safePost(sessionId, port, payload)) {
                pendingCommands[sessionId] = payload
            }
        } else {
            pendingCommands[sessionId] = payload
        }
    }

    private fun safePost(sessionId: String, port: WebExtension.Port, payload: JSONObject): Boolean {
        return try {
            port.postMessage(payload)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Port post failed for sessionId=$sessionId, re-queuing", e)
            ports.remove(sessionId, port)
            false
        }
    }

    private fun handleIncomingMessage(sessionId: String, raw: Any) {
        val json = when (raw) {
            is JSONObject -> raw
            is String -> try { JSONObject(raw) } catch (_: Exception) { null }
            else -> try { JSONObject(raw.toString()) } catch (_: Exception) { null }
        } ?: return

        val type = json.optString("type")
        val requestId = json.optString("requestId")

        when (type) {
            "ARENA_RESPONSE" -> {
                val text = json.optString("text", "")
                val isStreaming = json.optBoolean("isStreaming", false)
                val status = parseStatus(json.optString("status"), if (isStreaming) ArenaColumnStatus.STREAMING else ArenaColumnStatus.DONE)
                val actions = parseActions(json.optJSONArray("actions"))
                onBridgeEvent(
                    sessionId,
                    BridgeEvent.Response(
                        requestId = requestId,
                        text = text,
                        isStreaming = isStreaming,
                        status = status,
                        actions = actions
                    )
                )
            }
            "ARENA_STATUS" -> {
                val status = parseStatus(json.optString("status"), ArenaColumnStatus.IDLE)
                val error = json.optString("error").takeIf { it.isNotBlank() }
                val reason = json.optString("reason").takeIf { it.isNotBlank() }
                onBridgeEvent(
                    sessionId,
                    BridgeEvent.Status(
                        requestId = requestId,
                        status = status,
                        error = error,
                        reason = reason
                    )
                )
            }
        }
    }

    internal fun parseActions(arr: org.json.JSONArray?): List<ArenaAction> {
        if (arr == null || arr.length() == 0) return emptyList()
        val result = mutableListOf<ArenaAction>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id").trim()
            val label = item.optString("label").trim()
            if (id.isBlank() || label.isBlank()) continue
            val prompt = item.optString("prompt").trim().ifBlank { label }
            val kind = if (item.optString("kind").equals("option", ignoreCase = true)) {
                ArenaActionKind.OPTION
            } else {
                ArenaActionKind.FOLLOW_UP
            }
            result.add(
                ArenaAction(
                    id = id,
                    label = label.take(90),
                    prompt = prompt.take(200),
                    kind = kind
                )
            )
            if (result.size >= 4) break
        }
        return result
    }

    internal fun parseStatus(raw: String, fallback: ArenaColumnStatus): ArenaColumnStatus {
        return when (raw.uppercase()) {
            "READY", "IDLE" -> ArenaColumnStatus.IDLE
            "LOADING_PAGE" -> ArenaColumnStatus.LOADING_PAGE
            "DISPATCHING" -> ArenaColumnStatus.DISPATCHING
            "STREAMING" -> ArenaColumnStatus.STREAMING
            "DONE" -> ArenaColumnStatus.DONE
            "NEEDS_LOGIN" -> ArenaColumnStatus.NEEDS_LOGIN
            "ERROR" -> ArenaColumnStatus.ERROR
            else -> fallback
        }
    }
}
