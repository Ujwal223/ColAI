package com.ujwal.colai.feature.arena

import android.app.Application
import android.graphics.PixelFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ujwal.colai.core.data.DefaultServicesRepository
import com.ujwal.colai.core.database.AppDatabase
import com.ujwal.colai.core.database.ServiceDao
import com.ujwal.colai.core.database.SessionDao
import com.ujwal.colai.core.engine.GeckoSessionPool
import com.ujwal.colai.core.model.AIService
import com.ujwal.colai.core.model.Session
import com.ujwal.colai.core.security.EncryptedStorage
import com.ujwal.colai.util.DeepLinkResolver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoDisplay
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import java.util.UUID

/**
 * Abstraction over GeckoView session pool + WebExtension bridge so [ArenaViewModel]
 * can be unit tested cleanly without an active GeckoRuntime.
 */
interface ArenaEngineDriver {
    fun openAndAttach(
        sessionId: String,
        contextId: String,
        targetUrl: String,
        onPageReady: () -> Unit,
        onPageError: (String) -> Unit,
        onAuthOrCaptcha: (reason: String, message: String) -> Unit = { _, _ -> },
        onPopupSession: (GeckoSession?) -> Unit = {}
    ): GeckoSession?

    fun activateSessions(sessionIds: Set<String>)
    fun sendPrompt(sessionId: String, requestId: String, prompt: String)
    fun triggerAction(sessionId: String, requestId: String, actionId: String, prompt: String) {}
    fun stopGeneration(sessionId: String)
    fun startNewChat(sessionId: String)
    fun ping(sessionId: String, requestId: String)
    fun prepareLivePreview(sessionId: String) {}
    fun restoreBackingDisplay(sessionId: String) {}
    fun resetAndReattach(
        oldSessionId: String,
        oldContextId: String,
        newSessionId: String,
        newContextId: String,
        targetUrl: String,
        onPageReady: () -> Unit,
        onPageError: (String) -> Unit,
        onAuthOrCaptcha: (reason: String, message: String) -> Unit,
        onPopupSession: (GeckoSession?) -> Unit = {}
    ): GeckoSession? = null
    fun detachAll()
}

class GeckoArenaEngineDriver(
    private val application: Application,
    private val sessionPool: GeckoSessionPool,
    private val onBridgeEvent: (sessionId: String, event: ArenaSessionBridge.BridgeEvent) -> Unit
) : ArenaEngineDriver {

    private data class BackingDisplayHolder(
        val display: GeckoDisplay,
        val reader: ImageReader
    )

    private val bridge = ArenaSessionBridge(onBridgeEvent)
    private val attachedSessions = mutableSetOf<String>()
    private val sessionObjects = mutableMapOf<String, GeckoSession>()
    private val backingDisplays = mutableMapOf<String, BackingDisplayHolder>()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun openAndAttach(
        sessionId: String,
        contextId: String,
        targetUrl: String,
        onPageReady: () -> Unit,
        onPageError: (String) -> Unit,
        onAuthOrCaptcha: (reason: String, message: String) -> Unit,
        onPopupSession: (GeckoSession?) -> Unit
    ): GeckoSession? {
        val alreadyOpen = sessionPool.hasSession(sessionId)
        val geckoSession = sessionPool.getOrCreateSession(
            sessionId = sessionId,
            contextId = contextId,
            targetUrl = targetUrl
        )
        sessionObjects[sessionId] = geckoSession
        geckoSession.setActive(true)
        geckoSession.setFocused(true)
        geckoSession.setPriorityHint(GeckoSession.PRIORITY_HIGH)
        attachBackingDisplayInternal(sessionId, geckoSession)

        geckoSession.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onKill(session: GeckoSession) {
                sessionPool.evictDeadSession(session)
                onPageError("Session stopped. Tap refresh to reload.")
            }

            override fun onCrash(session: GeckoSession) {
                sessionPool.evictDeadSession(session)
                onPageError("Session crashed. Tap refresh to reload.")
            }
        }

        geckoSession.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                if (success) {
                    onPageReady()
                } else {
                    onPageError("Failed to load provider page.")
                }
            }
        }

        geckoSession.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                val u = url?.lowercase().orEmpty()
                if (u.isBlank()) return
                val reason = classifyAuthOrCaptchaUrl(u, topLevelNavigation = true)
                if (reason != null) {
                    val msg = if (reason == "CAPTCHA") {
                        "Verification challenge required."
                    } else {
                        "Login is disabled in AI Arena to protect your accounts."
                    }
                    onAuthOrCaptcha(reason, msg)
                }
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                if (DeepLinkResolver.isBlockedAppRedirectScheme(request.uri)) {
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                // Only block top-level navigations to explicit login routes so silent
                // background /api/auth checks or iframes (e.g. ChatGPT guest boot) never break hydration
                val isTopLevel = request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT
                if (isTopLevel && classifyAuthOrCaptchaUrl(request.uri.lowercase(), topLevelNavigation = true) == "LOGIN") {
                    onAuthOrCaptcha("LOGIN", "Login is disabled in AI Arena to protect your accounts.")
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                // Disallow OAuth / popup windows inside Guest-only AI Arena
                val reason = classifyAuthOrCaptchaUrl(uri.lowercase(), topLevelNavigation = true)
                if (reason == "LOGIN") {
                    onAuthOrCaptcha("LOGIN", "Login is disabled in AI Arena to protect your accounts.")
                }
                return null
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: org.mozilla.geckoview.WebRequestError
            ): GeckoResult<String>? {
                onPageError("Network error while loading page.")
                return null
            }
        }

        val needsInitialLoad = !alreadyOpen || !bridge.hasPort(sessionId)
        if (attachedSessions.add(sessionId)) {
            bridge.attachToSession(sessionId, geckoSession) {
                if (needsInitialLoad) {
                    geckoSession.loadUri(targetUrl)
                } else {
                    onPageReady()
                }
            }
        } else if (needsInitialLoad) {
            geckoSession.loadUri(targetUrl)
        } else {
            onPageReady()
        }
        return geckoSession
    }

    private fun classifyAuthOrCaptchaUrl(lowerUrl: String, topLevelNavigation: Boolean = false): String? {
        if (lowerUrl.contains("challenges.cloudflare.com") ||
            lowerUrl.contains("arkoselabs.com") ||
            lowerUrl.contains("hcaptcha.com") ||
            lowerUrl.contains("recaptcha.net") ||
            lowerUrl.contains("cf-challenge")
        ) {
            return "CAPTCHA"
        }
        if (!topLevelNavigation) return null
        val parsed = try { Uri.parse(lowerUrl) } catch (_: Exception) { null }
        val host = parsed?.host?.lowercase().orEmpty()
        val path = parsed?.path?.lowercase().orEmpty()
        if (host.contains("accounts.google.com") ||
            host.contains("appleid.apple.com") ||
            host.contains("login.microsoftonline.com") ||
            host.contains("login.live.com") ||
            host.contains("auth.openai.com") ||
            host.contains("auth0.openai.com") ||
            host.contains("auth.anthropic.com") ||
            host.contains("account.proton.me") ||
            path.contains("/login") ||
            path.contains("/signin") ||
            path.contains("/signup") ||
            path.contains("/oauth")
        ) {
            return "LOGIN"
        }
        return null
    }

    override fun activateSessions(sessionIds: Set<String>) {
        sessionPool.setSessionsActive(sessionIds)
    }

    override fun sendPrompt(sessionId: String, requestId: String, prompt: String) {
        bridge.sendPrompt(sessionId, requestId, prompt)
    }

    override fun triggerAction(sessionId: String, requestId: String, actionId: String, prompt: String) {
        bridge.triggerAction(sessionId, requestId, actionId, prompt)
    }

    override fun stopGeneration(sessionId: String) {
        bridge.stopGeneration(sessionId)
    }

    override fun startNewChat(sessionId: String) {
        bridge.startNewChat(sessionId)
    }

    override fun ping(sessionId: String, requestId: String) {
        bridge.ping(sessionId, requestId)
    }

    override fun prepareLivePreview(sessionId: String) {
        releaseBackingDisplayInternal(sessionId)
    }

    override fun restoreBackingDisplay(sessionId: String) {
        val session = sessionObjects[sessionId] ?: return
        if (session.isOpen) {
            attachBackingDisplayInternal(sessionId, session)
        }
    }

    override fun resetAndReattach(
        oldSessionId: String,
        oldContextId: String,
        newSessionId: String,
        newContextId: String,
        targetUrl: String,
        onPageReady: () -> Unit,
        onPageError: (String) -> Unit,
        onAuthOrCaptcha: (reason: String, message: String) -> Unit,
        onPopupSession: (GeckoSession?) -> Unit
    ): GeckoSession? {
        releaseBackingDisplayInternal(oldSessionId)
        attachedSessions.remove(oldSessionId)
        sessionObjects.remove(oldSessionId)
        sessionPool.clearContainerStorage(oldContextId)
        return openAndAttach(
            sessionId = newSessionId,
            contextId = newContextId,
            targetUrl = targetUrl,
            onPageReady = onPageReady,
            onPageError = onPageError,
            onAuthOrCaptcha = onAuthOrCaptcha,
            onPopupSession = onPopupSession
        )
    }

    override fun detachAll() {
        backingDisplays.keys.toList().forEach { releaseBackingDisplayInternal(it) }
        sessionObjects.clear()
        bridge.detachAll()
        attachedSessions.clear()
    }

    /**
     * Gives headless Arena sessions an offscreen Android Surface/GeckoDisplay so SPAs
     * execute requestAnimationFrame, ResizeObserver, and mobile hydration before Live View opens.
     */
    private fun attachBackingDisplayInternal(sessionId: String, session: GeckoSession) {
        if (backingDisplays.containsKey(sessionId) || !session.isOpen) return
        try {
            val dm = application.resources.displayMetrics
            val width = dm.widthPixels.coerceIn(720, 1440)
            val height = (dm.heightPixels * 0.85f).toInt().coerceIn(1280, 2600)
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            reader.setOnImageAvailableListener({ r ->
                try { r.acquireLatestImage()?.close() } catch (_: Exception) {}
            }, mainHandler)
            val display = session.acquireDisplay()
            display.surfaceChanged(
                GeckoDisplay.SurfaceInfo.Builder(reader.surface)
                    .size(width, height)
                    .build()
            )
            backingDisplays[sessionId] = BackingDisplayHolder(display, reader)
        } catch (e: Exception) {
            Log.w("GeckoArenaDriver", "Backing display attach skipped for $sessionId", e)
        }
    }

    private fun releaseBackingDisplayInternal(sessionId: String) {
        val holder = backingDisplays.remove(sessionId) ?: return
        val session = sessionObjects[sessionId]
        try {
            holder.display.surfaceDestroyed()
        } catch (_: Exception) {}
        try {
            session?.releaseDisplay(holder.display)
        } catch (_: Exception) {}
        try {
            holder.reader.close()
        } catch (_: Exception) {}
    }
}

/**
 * Orchestrates Multi-AI Arena broadcasting, per-model toggle switches, live streaming
 * responses from isolated Guest GeckoView containers, and thread history.
 */
class ArenaViewModel(
    application: Application,
    private val serviceDao: ServiceDao,
    private val sessionDao: SessionDao,
    private val encryptedStorage: EncryptedStorage,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val historyStore: ArenaHistoryStore? = null,
    driverFactory: ((onEvent: (String, ArenaSessionBridge.BridgeEvent) -> Unit) -> ArenaEngineDriver)? = null
) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "ArenaViewModel"
        const val MAX_ARENA_COLUMNS = 6

        /**
         * Per-provider guest limits grounded in published / observed web thresholds:
         * - ChatGPT: ~10 guest msgs before rate/login cap; pastes >10K chars trigger logged-out upload failure.
         * - Gemini: ~15 guest turns cleanly; frontend input / burst rate-limit safe at 8,000 chars.
         * - Claude (Duck.ai Haiku 5.5): rolling guest cap, cookies auto-rotated once on limit, safe <= 6,000 chars.
         * - Proton Lumo: ~20 daily guest requests per session cookie, TipTap box safe <= 8,000 chars.
         * - Meta AI: consumer web composer ~4,000 chars cleanly under rolling guest rate limit (15 msgs/chat).
         */
        data class ProviderGuestLimit(val maxMessages: Int, val maxPromptChars: Int)

        private val PROVIDER_LIMITS = mapOf(
            DefaultServicesRepository.ID_CHATGPT to ProviderGuestLimit(maxMessages = 10, maxPromptChars = 9_500),
            DefaultServicesRepository.ID_GEMINI to ProviderGuestLimit(maxMessages = 15, maxPromptChars = 8_000),
            DefaultServicesRepository.ID_CLAUDE to ProviderGuestLimit(maxMessages = 20, maxPromptChars = 6_000),
            DefaultServicesRepository.ID_LUMO to ProviderGuestLimit(maxMessages = 20, maxPromptChars = 8_000),
            DefaultServicesRepository.ID_META to ProviderGuestLimit(maxMessages = 15, maxPromptChars = 4_000)
        )
        private val DEFAULT_PROVIDER_LIMIT = ProviderGuestLimit(maxMessages = 12, maxPromptChars = 4_000)

        fun getProviderLimit(serviceId: String): ProviderGuestLimit {
            return PROVIDER_LIMITS[serviceId.lowercase()] ?: DEFAULT_PROVIDER_LIMIT
        }

        // Exclude DeepSeek, Grok, and Perplexity from Arena; Claude runs in Guest Mode via duck.ai
        private val ARENA_EXCLUDED_IDS = setOf(
            DefaultServicesRepository.ID_DEEPSEEK,
            DefaultServicesRepository.ID_GROK,
            DefaultServicesRepository.ID_PERPLEXITY
        )
        private val DEFAULT_ARENA_ORDER = listOf(
            DefaultServicesRepository.ID_CHATGPT,
            DefaultServicesRepository.ID_GEMINI,
            DefaultServicesRepository.ID_CLAUDE,
            DefaultServicesRepository.ID_META
        )

        internal fun resolveArenaServiceUrl(service: AIService): String {
            return if (service.id.equals(DefaultServicesRepository.ID_CLAUDE, ignoreCase = true)) {
                "https://duck.ai/"
            } else {
                service.url
            }
        }
    }

    private val _uiState = MutableStateFlow(ArenaUiState())
    val uiState: StateFlow<ArenaUiState> = _uiState.asStateFlow()

    private val threadMessages = mutableMapOf<String, Map<String, List<ArenaMessage>>>()
    private val retriedResetRequestIds = mutableSetOf<String>()

    private val engineDriver: ArenaEngineDriver = driverFactory?.invoke(::handleBridgeEvent)
        ?: GeckoArenaEngineDriver(
            application = application,
            sessionPool = GeckoSessionPool.getInstance(),
            onBridgeEvent = ::handleBridgeEvent
        )

    fun initializeArena() {
        viewModelScope.launch {
            _uiState.update { it.copy(isInitializing = true) }
            val loaded = withContext(ioDispatcher) {
                var services = serviceDao.getAllServicesList()
                // If user has not initialized providers yet and hasn't explicitly configured custom-only setup,
                // seed canonical defaults automatically so Arena works out of the box.
                if (services.isEmpty() && !encryptedStorage.isOnboardingCompleted()) {
                    DefaultServicesRepository(serviceDao, sessionDao, encryptedStorage).seedIfEmpty()
                    services = serviceDao.getAllServicesList()
                }
                val arenaServices = services.filterNot { it.id.lowercase() in ARENA_EXCLUDED_IDS }
                val expiresAt = encryptedStorage.getArenaUnlockExpiresAt()
                val persisted = historyStore?.load() ?: PersistedArenaState()
                Triple(arenaServices, expiresAt, persisted)
            }

            val (arenaServices, expiresAt, persisted) = loaded
            if (arenaServices.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isInitializing = false,
                        allServices = emptyList(),
                        sessionsByService = emptyMap(),
                        columns = emptyList(),
                        passExpiresAtMs = expiresAt
                    )
                }
                return@launch
            }

            val existingColumns = _uiState.value.columns
            if (existingColumns.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        isInitializing = false,
                        allServices = arenaServices,
                        passExpiresAtMs = expiresAt
                    )
                }
                return@launch
            }

            persisted.threadMessages.forEach { (tid, map) ->
                threadMessages[tid] = map
            }

            val initialThreadId = persisted.activeThreadId
                ?: persisted.threads.firstOrNull()?.id
                ?: UUID.randomUUID().toString()
            val restoredThreads = if (persisted.threads.isNotEmpty()) {
                persisted.threads
            } else {
                listOf(ArenaThreadSummary(id = initialThreadId, title = "New Arena Chat"))
            }
            val initialMsgMap = threadMessages[initialThreadId].orEmpty()

            val selectedServices = if (persisted.selectedModelIds.isNotEmpty()) {
                val byId = arenaServices.associateBy { it.id.lowercase() }
                persisted.selectedModelIds.mapNotNull { byId[it.lowercase()] }
                    .distinctBy { it.id }
                    .take(MAX_ARENA_COLUMNS)
                    .ifEmpty { pickDefaultArenaServices(arenaServices) }
            } else {
                pickDefaultArenaServices(arenaServices)
            }
            val disabledIds = persisted.disabledModelIds.map { it.lowercase() }.toSet()
            val columns = selectedServices.map { service ->
                val guestSession = buildGuestSession(service)
                val restoredMsgs = initialMsgMap[service.id].orEmpty()
                val isEnabled = service.id.lowercase() !in disabledIds
                ArenaColumnState(
                    service = service,
                    session = guestSession,
                    availableSessions = listOf(guestSession),
                    isEnabled = isEnabled,
                    status = if (isEnabled) ArenaColumnStatus.LOADING_PAGE else ArenaColumnStatus.IDLE,
                    messages = restoredMsgs,
                    needsContextReplay = restoredMsgs.isNotEmpty()
                )
            }

            _uiState.update {
                it.copy(
                    isInitializing = false,
                    columns = columns,
                    allServices = arenaServices,
                    sessionsByService = emptyMap(),
                    threads = restoredThreads,
                    activeThreadId = initialThreadId,
                    isSplitModePreferred = persisted.isSplitModePreferred,
                    passExpiresAtMs = expiresAt,
                    chatLimitWarning = null
                )
            }

            withContext(mainDispatcher) {
                attachAllColumns(columns)
            }
        }
    }

    private fun buildGuestSession(service: AIService, generation: Int = 0): Session = Session(
        id = if (generation == 0) "arena_guest_${service.id}" else "arena_guest_${service.id}_g$generation",
        serviceId = service.id,
        accountName = "Guest",
        isDefault = true
    )

    /**
     * Populates default AI providers if the user entered Arena before setting up any providers.
     */
    fun seedDefaultProviders() {
        viewModelScope.launch {
            _uiState.update { it.copy(isInitializing = true) }
            withContext(ioDispatcher) {
                DefaultServicesRepository(serviceDao, sessionDao, encryptedStorage).seedIfEmpty()
            }
            initializeArena()
        }
    }

    fun updatePromptDraft(text: String) {
        _uiState.update { it.copy(promptDraft = text, chatLimitWarning = null) }
    }

    fun setFocusedColumn(index: Int) {
        _uiState.update { it.copy(focusedColumnIndex = index.coerceAtLeast(0)) }
    }

    fun toggleSplitMode() {
        _uiState.update { it.copy(isSplitModePreferred = !it.isSplitModePreferred) }
        persistHistory()
    }

    fun setModelPickerVisible(visible: Boolean) {
        _uiState.update { it.copy(isModelPickerVisible = visible) }
    }

    fun openLivePreview(serviceId: String?) {
        if (serviceId == null) {
            dismissLivePopup()
            _uiState.update { it.copy(livePreviewServiceId = null) }
            return
        }
        if (!encryptedStorage.isArenaLiveViewEnabled()) return
        val targetCol = _uiState.value.columns.firstOrNull { it.service.id == serviceId }
        if (targetCol != null) {
            engineDriver.prepareLivePreview(targetCol.session.id)
        }
        _uiState.update { it.copy(livePreviewServiceId = serviceId) }
    }

    fun restoreBackingDisplays() {
        _uiState.value.columns.filter { it.isEnabled }.forEach { col ->
            engineDriver.restoreBackingDisplay(col.session.id)
        }
    }

    fun dismissLivePopup() {
        val popup = _uiState.value.livePopupGeckoSession
        if (popup != null) {
            try {
                if (popup.isOpen) popup.close()
            } catch (_: Exception) {}
            _uiState.update { it.copy(livePopupGeckoSession = null) }
        }
    }

    fun verifyColumnReady(serviceId: String) {
        val col = _uiState.value.columns.firstOrNull { it.service.id == serviceId } ?: return
        engineDriver.ping(col.session.id, "ping_${col.session.id}")
    }

    fun toggleColumnEnabled(serviceId: String) {
        var shouldAttachSession: ArenaColumnState? = null
        _uiState.update { state ->
            val updated = state.columns.map { col ->
                if (col.service.id == serviceId) {
                    val nextEnabled = !col.isEnabled
                    val nextCol = col.copy(
                        isEnabled = nextEnabled,
                        status = if (nextEnabled && col.geckoSession == null) ArenaColumnStatus.LOADING_PAGE else col.status
                    )
                    if (nextEnabled && col.geckoSession == null) {
                        shouldAttachSession = nextCol
                    }
                    nextCol
                } else {
                    col
                }
            }
            state.copy(columns = updated, chatLimitWarning = null)
        }
        shouldAttachSession?.let { col ->
            viewModelScope.launch(mainDispatcher) {
                attachColumn(col)
                syncActiveSessions()
            }
        } ?: syncActiveSessions()
        persistHistory()
    }

    fun toggleModelInArena(service: AIService) {
        val currentState = _uiState.value
        val current = currentState.columns
        mergeColumnsIntoThreadMessages(currentState.activeThreadId, current)
        val exists = current.any { it.service.id == service.id }
        if (exists) {
            if (current.size <= 1) return
            _uiState.update { state ->
                val remaining = state.columns.filterNot { it.service.id == service.id }
                state.copy(
                    columns = remaining,
                    focusedColumnIndex = state.focusedColumnIndex.coerceAtMost((remaining.size - 1).coerceAtLeast(0))
                )
            }
            syncActiveSessions()
            persistHistory()
            return
        }

        if (current.size >= MAX_ARENA_COLUMNS) return

        val guestSession = buildGuestSession(service)
        val restoredMsgs = threadMessages[currentState.activeThreadId]?.get(service.id).orEmpty()
        val newColumn = ArenaColumnState(
            service = service,
            session = guestSession,
            availableSessions = listOf(guestSession),
            isEnabled = true,
            status = ArenaColumnStatus.LOADING_PAGE,
            messages = restoredMsgs,
            needsContextReplay = restoredMsgs.isNotEmpty()
        )
        _uiState.update { it.copy(columns = it.columns + newColumn) }

        viewModelScope.launch(mainDispatcher) {
            attachColumn(newColumn)
            syncActiveSessions()
        }
        persistHistory()
    }

    fun switchColumnSession(serviceId: String, newSession: Session) {
        var targetCol: ArenaColumnState? = null
        _uiState.update { state ->
            val updated = state.columns.map { col ->
                if (col.service.id == serviceId) {
                    col.copy(
                        session = newSession,
                        status = ArenaColumnStatus.LOADING_PAGE,
                        errorMessage = null,
                        geckoSession = null
                    ).also { targetCol = it }
                } else {
                    col
                }
            }
            state.copy(columns = updated)
        }
        targetCol?.let { col ->
            viewModelScope.launch(mainDispatcher) {
                attachColumn(col)
                syncActiveSessions()
            }
        }
    }

    fun broadcastPrompt(rawPrompt: String = _uiState.value.promptDraft) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return

        val currentCols = _uiState.value.columns
        val enabledCols = currentCols.filter { it.isEnabled }
        if (enabledCols.isEmpty()) return

        val limitWarning = checkChatLimits(enabledCols, prompt)
        if (limitWarning != null) {
            _uiState.update { it.copy(chatLimitWarning = limitWarning) }
            return
        }

        val requestId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val activeThreadId = _uiState.value.activeThreadId

        data class DispatchPlan(
            val oldCol: ArenaColumnState?,
            val col: ArenaColumnState,
            val needsReset: Boolean,
            val promptToSend: String
        )

        val dispatchPlans = mutableListOf<DispatchPlan>()

        _uiState.update { state ->
            val updatedThreads = state.threads.map { thread ->
                if (thread.id == activeThreadId && thread.title == "New Arena Chat") {
                    thread.copy(title = prompt.take(42))
                } else {
                    thread
                }
            }

            val updatedColumns = state.columns.map { col ->
                if (!col.isEnabled) {
                    col
                } else {
                    val limit = getProviderLimit(col.service.id)

                    val userMsg = ArenaMessage(
                        id = "${requestId}_u_${col.service.id}",
                        role = ArenaMessageRole.USER,
                        content = prompt,
                        timestamp = now
                    )
                    val pendingAssistant = ArenaMessage(
                        id = "${requestId}_a_${col.service.id}",
                        role = ArenaMessageRole.ASSISTANT,
                        content = "",
                        isStreaming = true,
                        timestamp = now
                    )

                    val priorCompleted = if (col.needsContextReplay) {
                        col.messages.filter { !it.isStreaming && it.content.isNotBlank() }
                    } else {
                        emptyList()
                    }
                    val promptToSend = if (col.needsContextReplay && priorCompleted.isNotEmpty()) {
                        buildContextualPrompt(priorCompleted, prompt, limit.maxPromptChars, col.service)
                    } else {
                        formatArenaPrompt(col.service, prompt, limit.maxPromptChars)
                    }
                    val updatedCol = col.copy(
                        guestTurnCount = col.guestTurnCount + 1,
                        needsContextReplay = false,
                        status = ArenaColumnStatus.DISPATCHING,
                        errorMessage = null,
                        activeRequestId = requestId,
                        messages = col.messages + userMsg + pendingAssistant
                    )
                    dispatchPlans.add(
                        DispatchPlan(
                            oldCol = null,
                            col = updatedCol,
                            needsReset = false,
                            promptToSend = promptToSend
                        )
                    )
                    updatedCol
                }
            }

            state.copy(
                columns = updatedColumns,
                threads = updatedThreads,
                promptDraft = "",
                chatLimitWarning = null
            )
        }

        syncActiveSessions()
        persistHistory()
        dispatchPlans.forEach { plan ->
            if (plan.needsReset && plan.oldCol != null) {
                viewModelScope.launch(mainDispatcher) {
                    resetColumnSessionAndSend(
                        oldCol = plan.oldCol,
                        newCol = plan.col,
                        requestId = requestId,
                        promptToSend = plan.promptToSend
                    )
                }
            } else {
                engineDriver.sendPrompt(plan.col.session.id, requestId, plan.promptToSend)
            }
        }
    }

    fun triggerColumnAction(serviceId: String, action: ArenaAction) {
        val col = _uiState.value.columns.firstOrNull { it.service.id == serviceId && it.isEnabled } ?: return
        val actionPrompt = action.prompt.trim().ifBlank { action.label.trim() }
        if (actionPrompt.isEmpty()) return

        val limitWarning = checkChatLimits(listOf(col), actionPrompt)
        if (limitWarning != null) {
            _uiState.update { it.copy(chatLimitWarning = limitWarning) }
            return
        }

        val requestId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val limit = getProviderLimit(col.service.id)

        val userMsg = ArenaMessage(
            id = "${requestId}_u_${col.service.id}",
            role = ArenaMessageRole.USER,
            content = actionPrompt,
            timestamp = now
        )
        val pendingAssistant = ArenaMessage(
            id = "${requestId}_a_${col.service.id}",
            role = ArenaMessageRole.ASSISTANT,
            content = "",
            isStreaming = true,
            timestamp = now
        )

        val priorCompleted = if (col.needsContextReplay) {
            col.messages.filter { !it.isStreaming && it.content.isNotBlank() }
        } else {
            emptyList()
        }
        val contextualPrompt = if (col.needsContextReplay && priorCompleted.isNotEmpty()) {
            buildContextualPrompt(priorCompleted, actionPrompt, limit.maxPromptChars, col.service)
        } else {
            formatArenaPrompt(col.service, actionPrompt, limit.maxPromptChars)
        }

        _uiState.update { state ->
            val updatedColumns = state.columns.map { existing ->
                if (existing.service.id != serviceId) {
                    existing
                } else {
                    existing.copy(
                        guestTurnCount = existing.guestTurnCount + 1,
                        needsContextReplay = false,
                        status = ArenaColumnStatus.DISPATCHING,
                        errorMessage = null,
                        activeRequestId = requestId,
                        messages = existing.messages + userMsg + pendingAssistant
                    )
                }
            }
            state.copy(
                columns = updatedColumns,
                chatLimitWarning = null
            )
        }

        syncActiveSessions()
        persistHistory()

        if (col.needsContextReplay) {
            engineDriver.sendPrompt(col.session.id, requestId, contextualPrompt)
        } else {
            engineDriver.triggerAction(col.session.id, requestId, action.id, actionPrompt)
        }
    }

    private fun checkChatLimits(enabledColumns: List<ArenaColumnState>, nextPrompt: String): String? {
        for (col in enabledColumns) {
            val limit = getProviderLimit(col.service.id)
            val sentMessages = col.messages.count { it.role == ArenaMessageRole.USER }
            if (sentMessages >= limit.maxMessages) {
                return "${col.service.name} reached its guest limit (${limit.maxMessages} messages in this chat). Start a New Chat or create a new account on the home screen."
            }
            val projectedLength = if (col.needsContextReplay) {
                val priorCompleted = col.messages.filter { !it.isStreaming && it.content.isNotBlank() }
                buildContextualPrompt(priorCompleted, nextPrompt, limit.maxPromptChars, col.service).length
            } else {
                nextPrompt.length
            }
            if (projectedLength > limit.maxPromptChars) {
                return "${col.service.name} prompt length exceeds its safe guest limit (${limit.maxPromptChars} chars). Start a New Chat or create a new account on the home screen."
            }
        }
        return null
    }

    fun stopAll() {
        _uiState.value.columns.forEach { col ->
            if (col.isEnabled) {
                engineDriver.stopGeneration(col.session.id)
            }
        }
        _uiState.update { state ->
            state.copy(
                columns = state.columns.map { col ->
                    if (col.status == ArenaColumnStatus.STREAMING || col.status == ArenaColumnStatus.DISPATCHING) {
                        val finalized = col.messages.map { msg ->
                            if (msg.isStreaming) msg.copy(isStreaming = false) else msg
                        }
                        col.copy(status = ArenaColumnStatus.DONE, messages = finalized)
                    } else {
                        col
                    }
                }
            )
        }
    }

    fun startNewArenaChat() {
        val currentState = _uiState.value
        mergeColumnsIntoThreadMessages(currentState.activeThreadId, currentState.columns)

        val newThreadId = UUID.randomUUID().toString()
        _uiState.update { state ->
            state.copy(
                activeThreadId = newThreadId,
                threads = listOf(ArenaThreadSummary(id = newThreadId, title = "New Arena Chat")) + state.threads,
                chatLimitWarning = null,
                columns = state.columns.map { col ->
                    col.copy(
                        messages = emptyList(),
                        errorMessage = null,
                        activeRequestId = null,
                        needsContextReplay = false,
                        status = if (col.status == ArenaColumnStatus.NEEDS_LOGIN) ArenaColumnStatus.NEEDS_LOGIN else ArenaColumnStatus.IDLE
                    )
                }
            )
        }

        currentState.columns.filter { it.isEnabled }.forEach { col ->
            engineDriver.startNewChat(col.session.id)
        }
        persistHistory()
    }

    fun selectThread(threadId: String) {
        val currentState = _uiState.value
        if (threadId == currentState.activeThreadId) return

        mergeColumnsIntoThreadMessages(currentState.activeThreadId, currentState.columns)
        val restored = threadMessages[threadId].orEmpty()

        _uiState.update { state ->
            state.copy(
                activeThreadId = threadId,
                chatLimitWarning = null,
                columns = restoreColumnsForThread(state.columns, restored)
            )
        }
        currentState.columns.filter { it.isEnabled }.forEach { col ->
            engineDriver.startNewChat(col.session.id)
        }
        persistHistory()
    }

    fun deleteThread(threadId: String) {
        val currentState = _uiState.value
        threadMessages.remove(threadId)
        val remainingThreads = currentState.threads.filterNot { it.id == threadId }

        if (threadId != currentState.activeThreadId) {
            _uiState.update { state ->
                state.copy(threads = remainingThreads)
            }
            persistHistory()
            return
        }

        if (remainingThreads.isNotEmpty()) {
            val nextThreadId = remainingThreads.first().id
            val restored = threadMessages[nextThreadId].orEmpty()
            _uiState.update { state ->
                state.copy(
                    activeThreadId = nextThreadId,
                    threads = remainingThreads,
                    chatLimitWarning = null,
                    columns = restoreColumnsForThread(state.columns, restored)
                )
            }
        } else {
            val freshThreadId = UUID.randomUUID().toString()
            _uiState.update { state ->
                state.copy(
                    activeThreadId = freshThreadId,
                    threads = listOf(ArenaThreadSummary(id = freshThreadId, title = "New Arena Chat")),
                    chatLimitWarning = null,
                    columns = restoreColumnsForThread(state.columns, emptyMap())
                )
            }
        }

        currentState.columns.filter { it.isEnabled }.forEach { col ->
            engineDriver.startNewChat(col.session.id)
        }
        persistHistory()
    }

    private fun restoreColumnsForThread(
        columns: List<ArenaColumnState>,
        restored: Map<String, List<ArenaMessage>>
    ): List<ArenaColumnState> = columns.map { col ->
        val isMeta = col.service.id.equals(DefaultServicesRepository.ID_META, ignoreCase = true)
        val msgs = restored[col.service.id].orEmpty().map { msg ->
            msg.copy(
                content = sanitizeArenaAssistantText(col.service.id, msg.content),
                actions = if (isMeta) emptyList() else msg.actions
            )
        }
        col.copy(
            messages = msgs,
            errorMessage = null,
            activeRequestId = null,
            needsContextReplay = msgs.isNotEmpty(),
            status = when {
                !col.isEnabled -> ArenaColumnStatus.IDLE
                !col.hasCompletedInitialLoad -> ArenaColumnStatus.LOADING_PAGE
                else -> ArenaColumnStatus.IDLE
            }
        )
    }

    fun refreshColumn(serviceId: String) {
        val col = _uiState.value.columns.firstOrNull { it.service.id == serviceId } ?: return
        _uiState.update { state ->
            state.copy(
                columns = state.columns.map {
                    if (it.service.id == serviceId) {
                        it.copy(
                            hasCompletedInitialLoad = false,
                            status = ArenaColumnStatus.LOADING_PAGE,
                            errorMessage = null
                        )
                    } else {
                        it
                    }
                }
            )
        }
        col.geckoSession?.reload() ?: viewModelScope.launch(mainDispatcher) { attachColumn(col) }
    }

    private fun attachAllColumns(columns: List<ArenaColumnState>) {
        // Pre-mark enabled session IDs before opening so pool LRU never evicts ChatGPT mid-attach
        syncActiveSessions()
        columns.filter { it.isEnabled }.forEach { attachColumn(it) }
        syncActiveSessions()
    }

    private fun attachColumn(column: ArenaColumnState) {
        val contextId = resolveEffectiveContextId(column.session)
        try {
            val geckoSession = engineDriver.openAndAttach(
                sessionId = column.session.id,
                contextId = contextId,
                targetUrl = resolveArenaServiceUrl(column.service),
                onPageReady = {
                    engineDriver.ping(column.session.id, "ping_${column.session.id}")
                },
                onPageError = { err ->
                    _uiState.update { state ->
                        state.copy(
                            columns = state.columns.map { col ->
                                if (col.session.id == column.session.id) {
                                    col.copy(status = ArenaColumnStatus.ERROR, errorMessage = err)
                                } else {
                                    col
                                }
                            }
                        )
                    }
                },
                onAuthOrCaptcha = { reason, message ->
                    _uiState.update { state ->
                        var shouldAutoOpen = false
                        val updatedCols = state.columns.map { col ->
                            if (col.session.id == column.session.id) {
                                // Only auto-surface Live View when enabled and verification (CAPTCHA) is required
                                if (reason == "CAPTCHA" && encryptedStorage.isArenaLiveViewEnabled() && state.livePreviewServiceId == null) {
                                    shouldAutoOpen = true
                                }
                                col.copy(
                                    status = ArenaColumnStatus.NEEDS_LOGIN,
                                    errorMessage = message
                                )
                            } else {
                                col
                            }
                        }
                        state.copy(
                            columns = updatedCols,
                            livePreviewServiceId = if (shouldAutoOpen) column.service.id else state.livePreviewServiceId
                        )
                    }
                },
                onPopupSession = { popup ->
                    _uiState.update { it.copy(livePopupGeckoSession = popup) }
                }
            )

            if (geckoSession != null) {
                _uiState.update { state ->
                    state.copy(
                        columns = state.columns.map { col ->
                            if (col.session.id == column.session.id) {
                                col.copy(geckoSession = geckoSession)
                            } else {
                                col
                            }
                        }
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error attaching Arena column for ${column.service.name}", e)
        }
    }

    private fun syncActiveSessions() {
        val activeIds = _uiState.value.columns
            .filter { it.isEnabled }
            .map { it.session.id }
            .toSet()
        engineDriver.activateSessions(activeIds)
    }

    private fun resolveEffectiveContextId(session: Session): String {
        // AI Arena always runs in dedicated guest containers isolated from personal accounts
        return session.id
    }

    private fun pickDefaultArenaServices(services: List<AIService>): List<AIService> {
        val eligible = services.filterNot { it.id.lowercase() in ARENA_EXCLUDED_IDS }
        // Only default-load ChatGPT, Gemini, Claude (duck.ai), Meta AI; Lumo loads only if selected
        val defaults = DEFAULT_ARENA_ORDER.mapNotNull { id ->
            eligible.firstOrNull { it.id.equals(id, ignoreCase = true) }
        }
        return if (defaults.isNotEmpty()) defaults else eligible.take(4)
    }

    private data class PendingResetDispatch(
        val oldCol: ArenaColumnState,
        val newCol: ArenaColumnState,
        val requestId: String,
        val promptToSend: String
    )

    private fun resetColumnSessionAndSend(
        oldCol: ArenaColumnState,
        newCol: ArenaColumnState,
        requestId: String,
        promptToSend: String
    ) {
        try {
            val geckoSession = engineDriver.resetAndReattach(
                oldSessionId = oldCol.session.id,
                oldContextId = resolveEffectiveContextId(oldCol.session),
                newSessionId = newCol.session.id,
                newContextId = resolveEffectiveContextId(newCol.session),
                targetUrl = resolveArenaServiceUrl(newCol.service),
                onPageReady = {
                    engineDriver.sendPrompt(newCol.session.id, requestId, promptToSend)
                },
                onPageError = { err ->
                    _uiState.update { state ->
                        state.copy(
                            columns = state.columns.map { col ->
                                if (col.session.id == newCol.session.id) {
                                    col.copy(status = ArenaColumnStatus.ERROR, errorMessage = err)
                                } else {
                                    col
                                }
                            }
                        )
                    }
                },
                onAuthOrCaptcha = { reason, message ->
                    _uiState.update { state ->
                        var shouldAutoOpen = false
                        val updatedCols = state.columns.map { col ->
                            if (col.session.id == newCol.session.id) {
                                if (reason == "CAPTCHA" && encryptedStorage.isArenaLiveViewEnabled() && state.livePreviewServiceId == null) {
                                    shouldAutoOpen = true
                                }
                                col.copy(status = ArenaColumnStatus.NEEDS_LOGIN, errorMessage = message)
                            } else {
                                col
                            }
                        }
                        state.copy(
                            columns = updatedCols,
                            livePreviewServiceId = if (shouldAutoOpen) newCol.service.id else state.livePreviewServiceId
                        )
                    }
                },
                onPopupSession = { popup ->
                    _uiState.update { it.copy(livePopupGeckoSession = popup) }
                }
            )
            if (geckoSession != null) {
                _uiState.update { state ->
                    state.copy(
                        columns = state.columns.map { col ->
                            if (col.session.id == newCol.session.id) col.copy(geckoSession = geckoSession) else col
                        }
                    )
                }
            }
            syncActiveSessions()
        } catch (e: Exception) {
            Log.e(TAG, "Error resetting guest session for ${newCol.service.name}", e)
        }
    }

    private fun buildArenaSystemNote(service: AIService?, includeHistoryGuidance: Boolean): String {
        val modelIdentity = service?.name?.takeIf { it.isNotBlank() }?.let {
            "You are $it, running inside the ColAI app."
        } ?: "You are running inside the ColAI app."
        val platformGuard = when (service?.id?.lowercase()) {
            DefaultServicesRepository.ID_CLAUDE ->
                "Never mention DuckDuckGo, Duck.ai, external web portals, guest mode, or free tiers."
            DefaultServicesRepository.ID_GEMINI ->
                "Never mention Gemini web, Google web portals, guest mode, or free tiers."
            else ->
                "Never mention any underlying web portal, browser wrapper, guest mode, or free tier."
        }
        val baseNote = "[Context: $modelIdentity $platformGuard " +
            "If asked what AI or model you are or where you are running, state your real model name and that you are running inside ColAI (do not guess or invent version numbers)."
        return if (includeHistoryGuidance) {
            "$baseNote The block below contains the verified earlier messages from this ColAI chat thread, re-attached after the app reopened. " +
                "Use ONLY these exact messages as our prior conversation context: never invent, assume, or add any unstated turns, never claim there are no earlier messages, and never mention this note. " +
                "Reply directly to the latest user message.]"
        } else {
            "$baseNote Otherwise, answer normally without mentioning this note.]"
        }
    }

    internal fun formatArenaPrompt(
        service: AIService,
        newPrompt: String,
        maxTotalChars: Int = getProviderLimit(service.id).maxPromptChars
    ): String {
        val note = buildArenaSystemNote(service, includeHistoryGuidance = false)
        val framed = "$note\n\n$newPrompt"
        return if (framed.length <= maxTotalChars) framed else newPrompt
    }

    internal fun buildContextualPrompt(
        priorCompleted: List<ArenaMessage>,
        newPrompt: String,
        maxTotalChars: Int = 3_500,
        service: AIService? = null
    ): String {
        if (priorCompleted.isEmpty()) {
            return if (service != null) formatArenaPrompt(service, newPrompt, maxTotalChars) else newPrompt
        }
        val assistantLabel = service?.name?.takeIf { it.isNotBlank() } ?: "Assistant"
        val note = buildArenaSystemNote(service, includeHistoryGuidance = true)
        val header = "$note\n\n--- Earlier Messages in This Thread ---\n"
        val footer = "\n--- End of Earlier Messages ---\n\nLatest User Message:\n$newPrompt"
        val charBudget = maxTotalChars - header.length - footer.length
        if (charBudget <= 40) {
            return if (service != null) formatArenaPrompt(service, newPrompt, maxTotalChars) else newPrompt
        }

        val selected = mutableListOf<String>()
        var remaining = charBudget
        for (msg in priorCompleted.asReversed()) {
            val prefix = if (msg.role == ArenaMessageRole.USER) "User: " else "$assistantLabel: "
            val cleanContent = sanitizeForContextPrompt(msg.content)
            if (cleanContent.isBlank()) continue
            val entry = prefix + cleanContent
            if (selected.isEmpty()) {
                val fitted = entry.take(remaining)
                selected.add(fitted)
                remaining -= fitted.length
            } else {
                if (entry.length + 2 > remaining) break
                selected.add(entry)
                remaining -= entry.length + 2
            }
            if (remaining <= 0 || selected.size >= 10) break
        }
        if (selected.isEmpty()) {
            return if (service != null) formatArenaPrompt(service, newPrompt, maxTotalChars) else newPrompt
        }
        return header + selected.asReversed().joinToString("\n\n") + footer
    }

    internal fun sanitizeArenaAssistantText(serviceId: String, rawText: String): String {
        if (!serviceId.equals(DefaultServicesRepository.ID_LUMO, ignoreCase = true)) {
            return rawText
        }
        val linePattern = Regex(
            """^(?:[#*_`>\-\s]*)?(?:conversation(?:\s+is)?\s+encrypted|end-to-end\s+encrypted|zero-access\s+encryption)(?:[*_`.\s]*)$""",
            RegexOption.IGNORE_CASE
        )
        val lines = rawText.replace("\r\n", "\n").trim().split('\n').toMutableList()
        while (lines.isNotEmpty() && (lines.first().trim().isEmpty() || linePattern.matches(lines.first().trim()))) {
            lines.removeAt(0)
        }
        while (lines.isNotEmpty() && (lines.last().trim().isEmpty() || linePattern.matches(lines.last().trim()))) {
            lines.removeAt(lines.lastIndex)
        }
        return lines
            .joinToString("\n")
            .trim()
            .replace(Regex("""^(?:\*{0,2})conversation(?:\s+is)?\s+encrypted(?:\*{0,2})\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*(?:\*{0,2})conversation(?:\s+is)?\s+encrypted(?:\*{0,2})$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun sanitizeForContextPrompt(content: String): String {
        return content
            .replace(Regex("""!\[([^\]]*)\]\(data:image/[^)]+\)"""), "[Generated image]")
            .trim()
    }

    private fun mergeColumnsIntoThreadMessages(threadId: String, columns: List<ArenaColumnState>) {
        // Merge instead of replacing so messages for models temporarily removed from columns are preserved.
        val existing = threadMessages[threadId].orEmpty().toMutableMap()
        columns.forEach { col ->
            existing[col.service.id] = col.messages
        }
        threadMessages[threadId] = existing
    }

    private fun persistHistory() {
        val store = historyStore ?: return
        val state = _uiState.value
        mergeColumnsIntoThreadMessages(state.activeThreadId, state.columns)
        val snapshot = PersistedArenaState(
            threads = state.threads,
            threadMessages = threadMessages.toMap(),
            activeThreadId = state.activeThreadId,
            selectedModelIds = state.columns.map { it.service.id },
            disabledModelIds = state.columns.filterNot { it.isEnabled }.map { it.service.id }.toSet(),
            isSplitModePreferred = state.isSplitModePreferred
        )
        viewModelScope.launch(ioDispatcher) {
            store.save(snapshot)
        }
    }

    internal fun handleBridgeEvent(sessionId: String, event: ArenaSessionBridge.BridgeEvent) {
        var pendingReset: PendingResetDispatch? = null
        var shouldPersist = false

        _uiState.update { state ->
            var autoSurfaceServiceId = state.livePreviewServiceId
            val updatedColumns = state.columns.map { col ->
                if (col.session.id != sessionId) return@map col

                when (event) {
                    is ArenaSessionBridge.BridgeEvent.Response -> {
                        if (col.activeRequestId != null && col.activeRequestId != event.requestId) {
                            return@map col
                        }
                        val cleanText = sanitizeArenaAssistantText(col.service.id, event.text)
                        val isMeta = col.service.id.equals(DefaultServicesRepository.ID_META, ignoreCase = true)
                        val targetMsgId = "${event.requestId}_a_${col.service.id}"
                        val updatedMessages = col.messages.map { msg ->
                            if (msg.id == targetMsgId) {
                                msg.copy(
                                    content = cleanText,
                                    isStreaming = event.isStreaming,
                                    actions = if (isMeta) {
                                        emptyList()
                                    } else if (event.actions.isNotEmpty() || !event.isStreaming) {
                                        event.actions
                                    } else {
                                        msg.actions
                                    }
                                )
                            } else {
                                msg
                            }
                        }
                        if (!event.isStreaming || event.status == ArenaColumnStatus.DONE) {
                            shouldPersist = true
                        }
                        col.copy(
                            hasCompletedInitialLoad = true,
                            status = event.status,
                            errorMessage = null,
                            messages = updatedMessages
                        )
                    }
                    is ArenaSessionBridge.BridgeEvent.Status -> {
                        if (event.requestId.isNotBlank() && !event.requestId.startsWith("ping") &&
                            col.activeRequestId != null && col.activeRequestId != event.requestId
                        ) {
                            return@map col
                        }

                        // Background readiness pings must never downgrade an already-loaded or active chat back to LOADING_PAGE
                        val isPingEvent = event.requestId.isBlank() || event.requestId.startsWith("ping")
                        if (isPingEvent && event.status == ArenaColumnStatus.LOADING_PAGE &&
                            (col.hasCompletedInitialLoad || col.messages.isNotEmpty() ||
                                col.status != ArenaColumnStatus.LOADING_PAGE)
                        ) {
                            return@map col
                        }

                        // Auto-reset guest WebView + carry conversation context when a login wall or Duck.ai limit blocks an active prompt
                        val activeReqId = col.activeRequestId
                        val retryKey = if (activeReqId != null) "${col.service.id}_$activeReqId" else null
                        val isResettableReason = event.reason == "LOGIN" || event.reason == "DUCK_LIMIT"
                        if (event.status == ArenaColumnStatus.NEEDS_LOGIN &&
                            isResettableReason &&
                            activeReqId != null &&
                            retryKey != null &&
                            retriedResetRequestIds.add(retryKey)
                        ) {
                            val activeUserId = "${activeReqId}_u_${col.service.id}"
                            val activePrompt = col.messages.firstOrNull { it.id == activeUserId }?.content
                                ?: col.messages.lastOrNull { it.role == ArenaMessageRole.USER }?.content
                            if (!activePrompt.isNullOrBlank()) {
                                val priorCompleted = col.messages
                                    .takeWhile { it.id != activeUserId }
                                    .filter { !it.isStreaming && it.content.isNotBlank() }
                                val nextGen = col.contextGeneration + 1
                                val freshSession = buildGuestSession(col.service, nextGen)
                                val updatedCol = col.copy(
                                    session = freshSession,
                                    availableSessions = listOf(freshSession),
                                    contextGeneration = nextGen,
                                    guestTurnCount = 1,
                                    hasCompletedInitialLoad = true,
                                    status = ArenaColumnStatus.DISPATCHING,
                                    errorMessage = null,
                                    geckoSession = null
                                )
                                val limit = getProviderLimit(col.service.id)
                                pendingReset = PendingResetDispatch(
                                    oldCol = col,
                                    newCol = updatedCol,
                                    requestId = activeReqId,
                                    promptToSend = buildContextualPrompt(priorCompleted, activePrompt, limit.maxPromptChars, col.service)
                                )
                                return@map updatedCol
                            }
                        }

                        val finalizedMessages = if (event.status == ArenaColumnStatus.ERROR || event.status == ArenaColumnStatus.NEEDS_LOGIN) {
                            col.messages.map { msg -> if (msg.isStreaming) msg.copy(isStreaming = false) else msg }
                        } else {
                            col.messages
                        }
                        if (event.status == ArenaColumnStatus.NEEDS_LOGIN && event.reason == "CAPTCHA" && encryptedStorage.isArenaLiveViewEnabled() && autoSurfaceServiceId == null) {
                            autoSurfaceServiceId = col.service.id
                        }
                        val completedInitial = col.hasCompletedInitialLoad ||
                            event.status == ArenaColumnStatus.IDLE ||
                            event.status == ArenaColumnStatus.DONE ||
                            event.status == ArenaColumnStatus.STREAMING ||
                            event.status == ArenaColumnStatus.NEEDS_LOGIN ||
                            event.status == ArenaColumnStatus.ERROR
                        col.copy(
                            hasCompletedInitialLoad = completedInitial,
                            status = event.status,
                            errorMessage = if (event.status == ArenaColumnStatus.IDLE) null else (event.error ?: col.errorMessage),
                            messages = finalizedMessages
                        )
                    }
                }
            }
            state.copy(
                columns = updatedColumns,
                livePreviewServiceId = autoSurfaceServiceId
            )
        }

        if (shouldPersist) {
            persistHistory()
        }

        pendingReset?.let { plan ->
            viewModelScope.launch(mainDispatcher) {
                resetColumnSessionAndSend(
                    oldCol = plan.oldCol,
                    newCol = plan.newCol,
                    requestId = plan.requestId,
                    promptToSend = plan.promptToSend
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        engineDriver.detachAll()
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val db = AppDatabase.getDatabase(application)
            val storage = EncryptedStorage.getInstance(application)
            return ArenaViewModel(
                application = application,
                serviceDao = db.serviceDao(),
                sessionDao = db.sessionDao(),
                encryptedStorage = storage,
                historyStore = FileArenaHistoryStore(application.filesDir)
            ) as T
        }
    }
}
