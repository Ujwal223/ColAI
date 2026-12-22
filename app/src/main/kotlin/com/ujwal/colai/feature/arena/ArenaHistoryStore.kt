package com.ujwal.colai.feature.arena

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PersistedArenaState(
    val threads: List<ArenaThreadSummary> = emptyList(),
    val threadMessages: Map<String, Map<String, List<ArenaMessage>>> = emptyMap(),
    val activeThreadId: String? = null,
    val selectedModelIds: List<String> = emptyList(),
    val disabledModelIds: Set<String> = emptySet(),
    val isSplitModePreferred: Boolean = false
)

interface ArenaHistoryStore {
    suspend fun load(): PersistedArenaState
    suspend fun save(state: PersistedArenaState)
}

/**
 * Atomic JSON file store in app-private filesDir so Arena threads and messages
 * persist locally across restarts without altering Room database schemas.
 */
class FileArenaHistoryStore(
    private val filesDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ArenaHistoryStore {

    companion object {
        private const val FILE_NAME = "arena_history_v1.json"
        private const val MAX_THREADS = 25
        private const val MAX_MESSAGES_PER_COLUMN = 40
    }

    private val historyFile = File(filesDir, FILE_NAME)

    override suspend fun load(): PersistedArenaState = withContext(ioDispatcher) {
        if (!historyFile.exists()) return@withContext PersistedArenaState()
        try {
            val raw = historyFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return@withContext PersistedArenaState()
            val root = JSONObject(raw)
            val activeThreadId = root.optString("activeThreadId").takeIf { it.isNotBlank() }

            val selectedArr = root.optJSONArray("selectedModelIds")
            val selectedModelIds = buildList {
                if (selectedArr != null) {
                    for (i in 0 until selectedArr.length()) {
                        val id = selectedArr.optString(i).trim()
                        if (id.isNotBlank()) add(id)
                    }
                }
            }

            val disabledArr = root.optJSONArray("disabledModelIds")
            val disabledModelIds = buildSet {
                if (disabledArr != null) {
                    for (i in 0 until disabledArr.length()) {
                        val id = disabledArr.optString(i).trim()
                        if (id.isNotBlank()) add(id)
                    }
                }
            }

            val isSplitModePreferred = root.optBoolean("isSplitModePreferred", false)

            val threadsArr = root.optJSONArray("threads") ?: JSONArray()
            val threads = buildList {
                for (i in 0 until threadsArr.length()) {
                    val obj = threadsArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    if (id.isBlank()) continue
                    add(
                        ArenaThreadSummary(
                            id = id,
                            title = obj.optString("title", "New Arena Chat"),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }

            val msgMapObj = root.optJSONObject("threadMessages") ?: JSONObject()
            val threadMessages = mutableMapOf<String, Map<String, List<ArenaMessage>>>()
            val threadKeys = msgMapObj.keys()
            while (threadKeys.hasNext()) {
                val threadId = threadKeys.next()
                val svcMapObj = msgMapObj.optJSONObject(threadId) ?: continue
                val svcMap = mutableMapOf<String, List<ArenaMessage>>()
                val svcKeys = svcMapObj.keys()
                while (svcKeys.hasNext()) {
                    val serviceId = svcKeys.next()
                    val arr = svcMapObj.optJSONArray(serviceId) ?: continue
                    val msgs = buildList {
                        for (j in 0 until arr.length()) {
                            val m = arr.optJSONObject(j) ?: continue
                            val role = if (m.optString("role") == ArenaMessageRole.USER.name) {
                                ArenaMessageRole.USER
                            } else {
                                ArenaMessageRole.ASSISTANT
                            }
                            val actionsArr = m.optJSONArray("actions")
                            val actions = buildList {
                                if (actionsArr != null) {
                                    for (k in 0 until actionsArr.length()) {
                                        val a = actionsArr.optJSONObject(k) ?: continue
                                        val aId = a.optString("id").trim()
                                        val aLabel = a.optString("label").trim()
                                        if (aId.isBlank() || aLabel.isBlank()) continue
                                        val aKind = if (a.optString("kind").equals(ArenaActionKind.OPTION.name, ignoreCase = true)) {
                                            ArenaActionKind.OPTION
                                        } else {
                                            ArenaActionKind.FOLLOW_UP
                                        }
                                        add(
                                            ArenaAction(
                                                id = aId,
                                                label = aLabel,
                                                prompt = a.optString("prompt").trim().ifBlank { aLabel },
                                                kind = aKind
                                            )
                                        )
                                    }
                                }
                            }
                            add(
                                ArenaMessage(
                                    id = m.optString("id"),
                                    role = role,
                                    content = m.optString("content"),
                                    isStreaming = false,
                                    timestamp = m.optLong("timestamp", System.currentTimeMillis()),
                                    actions = actions
                                )
                            )
                        }
                    }
                    svcMap[serviceId] = msgs
                }
                threadMessages[threadId] = svcMap
            }

            PersistedArenaState(
                threads = threads,
                threadMessages = threadMessages,
                activeThreadId = activeThreadId,
                selectedModelIds = selectedModelIds,
                disabledModelIds = disabledModelIds,
                isSplitModePreferred = isSplitModePreferred
            )
        } catch (_: Exception) {
            PersistedArenaState()
        }
    }

    override suspend fun save(state: PersistedArenaState) = withContext(ioDispatcher) {
        try {
            if (!filesDir.exists()) filesDir.mkdirs()

            val boundedThreads = state.threads.take(MAX_THREADS)
            val allowedThreadIds = boundedThreads.mapTo(mutableSetOf()) { it.id }

            val root = JSONObject()
            root.put("activeThreadId", state.activeThreadId.orEmpty())
            root.put("isSplitModePreferred", state.isSplitModePreferred)
            root.put("selectedModelIds", JSONArray().apply { state.selectedModelIds.forEach { put(it) } })
            root.put("disabledModelIds", JSONArray().apply { state.disabledModelIds.forEach { put(it) } })

            val threadsArr = JSONArray()
            boundedThreads.forEach { t ->
                threadsArr.put(
                    JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("createdAt", t.createdAt)
                    }
                )
            }
            root.put("threads", threadsArr)

            val msgMapObj = JSONObject()
            state.threadMessages.forEach { (threadId, svcMap) ->
                if (threadId !in allowedThreadIds) return@forEach
                val svcMapObj = JSONObject()
                svcMap.forEach { (serviceId, msgs) ->
                    val arr = JSONArray()
                    msgs.takeLast(MAX_MESSAGES_PER_COLUMN).forEach { msg ->
                        if (msg.content.isNotBlank()) {
                            arr.put(
                                JSONObject().apply {
                                    put("id", msg.id)
                                    put("role", msg.role.name)
                                    put("content", msg.content)
                                    put("timestamp", msg.timestamp)
                                    if (!msg.isStreaming && msg.actions.isNotEmpty()) {
                                        val actionsArr = JSONArray()
                                        msg.actions.forEach { act ->
                                            actionsArr.put(
                                                JSONObject().apply {
                                                    put("id", act.id)
                                                    put("label", act.label)
                                                    put("prompt", act.prompt)
                                                    put("kind", act.kind.name)
                                                }
                                            )
                                        }
                                        put("actions", actionsArr)
                                    }
                                }
                            )
                        }
                    }
                    svcMapObj.put(serviceId, arr)
                }
                msgMapObj.put(threadId, svcMapObj)
            }
            root.put("threadMessages", msgMapObj)

            val tmpFile = File(filesDir, "$FILE_NAME.tmp")
            tmpFile.writeText(root.toString(), Charsets.UTF_8)
            if (!tmpFile.renameTo(historyFile)) {
                historyFile.writeText(root.toString(), Charsets.UTF_8)
                tmpFile.delete()
            }
        } catch (_: Exception) {}
    }
}
