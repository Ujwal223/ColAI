package com.ujwal.colai.feature.arena

import android.app.Application
import android.content.SharedPreferences
import com.ujwal.colai.core.data.DefaultServicesRepository
import com.ujwal.colai.core.database.ServiceDao
import com.ujwal.colai.core.database.SessionDao
import com.ujwal.colai.core.model.AIService
import com.ujwal.colai.core.model.Session
import com.ujwal.colai.core.security.EncryptedStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mozilla.geckoview.GeckoSession

@OptIn(ExperimentalCoroutinesApi::class)
class ArenaViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var serviceDao: FakeServiceDao
    private lateinit var sessionDao: FakeSessionDao
    private lateinit var storage: EncryptedStorage
    private lateinit var fakeDriver: FakeArenaEngineDriver

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        serviceDao = FakeServiceDao()
        sessionDao = FakeSessionDao()
        storage = EncryptedStorage.forTesting(createDummyPrefs())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun seedDefaultServices(count: Int = 5) {
        val services = DefaultServicesRepository.getDefaultServices().take(count)
        serviceDao.inserted.addAll(services)
        services.forEach { svc ->
            sessionDao.inserted.add(
                Session(
                    id = "sess_${svc.id}",
                    serviceId = svc.id,
                    accountName = "Personal",
                    isDefault = true
                )
            )
        }
    }

    private fun createViewModel(historyStore: ArenaHistoryStore? = null): ArenaViewModel {
        return ArenaViewModel(
            application = Application(),
            serviceDao = serviceDao,
            sessionDao = sessionDao,
            encryptedStorage = storage,
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher,
            historyStore = historyStore,
            driverFactory = { onEvent ->
                FakeArenaEngineDriver(onEvent).also { fakeDriver = it }
            }
        )
    }

    @Test
    fun testInitializeArenaSelectsDefaultFourModelsInPriorityOrder() = runTest {
        seedDefaultServices(count = 8)
        val vm = createViewModel()
        vm.initializeArena()

        val state = vm.uiState.value
        assertEquals(4, state.columns.size)
        assertEquals(listOf("chatgpt", "gemini", "claude", "meta"), state.columns.map { it.service.id })
        assertEquals("https://duck.ai/", ArenaViewModel.resolveArenaServiceUrl(state.columns[2].service))
        assertTrue(state.allServices.none { it.id == "deepseek" || it.id == "grok" || it.id == "perplexity" })
        // Lumo remains selectable in allServices without early preloading
        assertTrue(state.allServices.any { it.id == "lumo" })
        assertTrue(state.columns.all { it.session.id.startsWith("arena_guest_") })
        assertTrue(state.columns.all { it.isEnabled })
        assertEquals(listOf("arena_guest_chatgpt", "arena_guest_gemini", "arena_guest_claude", "arena_guest_meta"), fakeDriver.openedSessions)
    }

    @Test
    fun testBroadcastSkipsDisabledColumnsAndStreamsResponses() = runTest {
        seedDefaultServices(count = 8)
        val vm = createViewModel()
        vm.initializeArena()

        // Disable Gemini among the 4 active guest providers
        vm.toggleColumnEnabled("gemini")
        assertFalse(vm.uiState.value.columns.first { it.service.id == "gemini" }.isEnabled)

        vm.broadcastPrompt("Compare Kotlin and Rust")

        // Only enabled guest sessions should receive the prompt
        assertEquals(
            setOf("arena_guest_chatgpt", "arena_guest_claude", "arena_guest_meta"),
            fakeDriver.sentPrompts.map { it.first }.toSet()
        )

        val chatGptReqId = fakeDriver.sentPrompts.first { it.first == "arena_guest_chatgpt" }.second
        fakeDriver.emit(
            "arena_guest_chatgpt",
            ArenaSessionBridge.BridgeEvent.Response(
                requestId = chatGptReqId,
                text = "Kotlin excels on JVM/Android.",
                isStreaming = true,
                status = ArenaColumnStatus.STREAMING
            )
        )

        var chatCol = vm.uiState.value.columns.first { it.service.id == "chatgpt" }
        assertEquals(ArenaColumnStatus.STREAMING, chatCol.status)
        assertEquals("Kotlin excels on JVM/Android.", chatCol.messages.last().content)
        assertTrue(chatCol.messages.last().isStreaming)

        fakeDriver.emit(
            "arena_guest_chatgpt",
            ArenaSessionBridge.BridgeEvent.Response(
                requestId = chatGptReqId,
                text = "Kotlin excels on JVM/Android. Rust excels at systems.",
                isStreaming = false,
                status = ArenaColumnStatus.DONE
            )
        )

        chatCol = vm.uiState.value.columns.first { it.service.id == "chatgpt" }
        assertEquals(ArenaColumnStatus.DONE, chatCol.status)
        assertFalse(chatCol.messages.last().isStreaming)
        assertEquals("Compare Kotlin and Rust", vm.uiState.value.threads.first().title)
    }

    @Test
    fun testLoginBlockedInArenaRetriesResetOnceThenStops() = runTest {
        seedDefaultServices(count = 6)
        val vm = createViewModel()
        vm.initializeArena()
        vm.broadcastPrompt("Hello")

        val reqId = fakeDriver.sentPrompts.first { it.first == "arena_guest_chatgpt" }.second
        fakeDriver.emit(
            "arena_guest_chatgpt",
            ArenaSessionBridge.BridgeEvent.Status(
                requestId = reqId,
                status = ArenaColumnStatus.NEEDS_LOGIN,
                error = "Guest limit reached",
                reason = "LOGIN"
            )
        )

        // First LOGIN failure during an active prompt auto-resets container & re-dispatches once
        assertEquals(listOf("arena_guest_chatgpt" to "arena_guest_chatgpt_g1"), fakeDriver.resetSessions)
        assertTrue(fakeDriver.sentPrompts.any { it.first == "arena_guest_chatgpt_g1" && it.second == reqId })

        // Second LOGIN failure on the rotated session stops without infinite loop and without opening login UI
        fakeDriver.emit(
            "arena_guest_chatgpt_g1",
            ArenaSessionBridge.BridgeEvent.Status(
                requestId = reqId,
                status = ArenaColumnStatus.NEEDS_LOGIN,
                error = "Login is disabled in AI Arena to protect your accounts.",
                reason = "LOGIN"
            )
        )

        val chatCol = vm.uiState.value.columns.first { it.service.id == "chatgpt" }
        assertEquals(ArenaColumnStatus.NEEDS_LOGIN, chatCol.status)
        assertFalse(chatCol.messages.last().isStreaming)
        assertEquals(null, vm.uiState.value.livePreviewServiceId)

        vm.stopAll()
        assertFalse(vm.uiState.value.isAnyStreaming)
    }

    @Test
    fun testExcludesPerplexityEvenIfPresentInPersistedSelection() = runTest {
        seedDefaultServices(count = 8)
        val store = FakeHistoryStore().apply {
            savedState = PersistedArenaState(
                threads = listOf(ArenaThreadSummary(id = "t1", title = "Saved")),
                activeThreadId = "t1",
                selectedModelIds = listOf("chatgpt", "perplexity", "lumo")
            )
        }
        val vm = createViewModel(historyStore = store)
        vm.initializeArena()

        val state = vm.uiState.value
        assertTrue(state.allServices.none { it.id == DefaultServicesRepository.ID_PERPLEXITY })
        assertEquals(listOf("chatgpt", "lumo"), state.columns.map { it.service.id })
    }

    @Test
    fun testCaptchaChallengeRespectsLiveViewSetting() = runTest {
        seedDefaultServices(count = 6)
        val vm = createViewModel()
        vm.initializeArena()

        // Default off: CAPTCHA sets NEEDS_LOGIN without opening Live View
        fakeDriver.triggerAuthOrCaptcha("arena_guest_chatgpt", "CAPTCHA", "Verification challenge required.")

        var state = vm.uiState.value
        var chatCol = state.columns.first { it.service.id == "chatgpt" }
        assertEquals(ArenaColumnStatus.NEEDS_LOGIN, chatCol.status)
        assertEquals(null, state.livePreviewServiceId)

        // Enabled via hidden developer toggle: CAPTCHA auto-opens Live View
        storage.setArenaLiveViewEnabled(true)
        fakeDriver.triggerAuthOrCaptcha("arena_guest_gemini", "CAPTCHA", "Verification challenge required.")

        state = vm.uiState.value
        chatCol = state.columns.first { it.service.id == "gemini" }
        assertEquals(ArenaColumnStatus.NEEDS_LOGIN, chatCol.status)
        assertEquals("gemini", state.livePreviewServiceId)
    }

    @Test
    fun testFormatArenaPassRemaining() {
        assertEquals(null, formatArenaPassRemaining(0L))
        assertEquals(null, formatArenaPassRemaining(-1_000L))
        assertEquals("1m left", formatArenaPassRemaining(30_000L))
        assertEquals("59m left", formatArenaPassRemaining(59L * 60_000L))
        assertEquals("1h left", formatArenaPassRemaining(60L * 60_000L))
        assertEquals("1h 1m left", formatArenaPassRemaining(61L * 60_000L))
        assertEquals("2h left", formatArenaPassRemaining(120L * 60_000L))
        assertEquals("2h left", formatArenaPassRemaining(150L * 60_000L))
    }

    @Test
    fun testInitializeArenaWithNoProvidersSetsEmptyAndSeedsOnRequest() = runTest {
        storage.setOnboardingCompleted(true)
        val vm = createViewModel()
        vm.initializeArena()

        assertFalse(vm.uiState.value.isInitializing)
        assertTrue(vm.uiState.value.columns.isEmpty())

        vm.seedDefaultProviders()
        assertFalse(vm.uiState.value.isInitializing)
        assertEquals(4, vm.uiState.value.columns.size)
    }

    @Test
    fun testNewChatAndThreadSwitchingPreservesMessages() = runTest {
        seedDefaultServices(count = 2)
        val vm = createViewModel()
        vm.initializeArena()

        val firstThreadId = vm.uiState.value.activeThreadId
        vm.broadcastPrompt("First prompt")
        assertEquals(2, vm.uiState.value.columns.first().messages.size)

        vm.startNewArenaChat()
        assertEquals(2, vm.uiState.value.threads.size)
        assertEquals(0, vm.uiState.value.columns.first().messages.size)

        vm.selectThread(firstThreadId)
        assertEquals(firstThreadId, vm.uiState.value.activeThreadId)
        assertEquals(2, vm.uiState.value.columns.first().messages.size)
    }

    @Test
    fun testLocalHistoryPersistsAndReplaysContextAfterRestart() = runTest {
        seedDefaultServices(count = 8)
        val store = FakeHistoryStore()

        // Session 1: send prompt and receive response
        val vm1 = createViewModel(historyStore = store)
        vm1.initializeArena()
        vm1.broadcastPrompt("Explain gravity")
        val req1 = fakeDriver.sentPrompts.first { it.first == "arena_guest_chatgpt" }.second
        fakeDriver.emit(
            "arena_guest_chatgpt",
            ArenaSessionBridge.BridgeEvent.Response(req1, "Gravity curves spacetime.", false, ArenaColumnStatus.DONE)
        )
        assertTrue(store.savedState.threads.isNotEmpty())

        // Session 2 (fresh ViewModel mimicking app restart): history loads locally and next prompt replays context
        val vm2 = createViewModel(historyStore = store)
        vm2.initializeArena()
        val restoredCol = vm2.uiState.value.columns.first { it.service.id == "chatgpt" }
        assertEquals(2, restoredCol.messages.size)
        assertTrue(restoredCol.needsContextReplay)

        vm2.broadcastPrompt("Give an example")
        val sentAfterRestart = fakeDriver.sentPrompts.last { it.first == "arena_guest_chatgpt" }.third
        assertTrue(sentAfterRestart.contains("Explain gravity"))
        assertTrue(sentAfterRestart.contains("Gravity curves spacetime."))
        assertTrue(sentAfterRestart.contains("Give an example"))
    }

    @Test
    fun testProviderLimitBlocksSendingAndSuggestsNewChatOrAccount() = runTest {
        seedDefaultServices(count = 8)
        val vm = createViewModel()
        vm.initializeArena()

        val chatGptLimit = ArenaViewModel.getProviderLimit("chatgpt").maxMessages
        for (i in 1..chatGptLimit) {
            vm.broadcastPrompt("Prompt $i")
            val activeSession = vm.uiState.value.columns.first { it.service.id == "chatgpt" }.session.id
            val req = fakeDriver.sentPrompts.last { it.first == activeSession }.second
            fakeDriver.emit(
                activeSession,
                ArenaSessionBridge.BridgeEvent.Response(req, "Answer $i", false, ArenaColumnStatus.DONE)
            )
        }

        val countBeforeBlockedSend = fakeDriver.sentPrompts.size
        vm.updatePromptDraft("One too many")
        vm.broadcastPrompt()

        assertEquals(countBeforeBlockedSend, fakeDriver.sentPrompts.size)
        assertTrue(vm.uiState.value.chatLimitWarning?.contains("guest limit", ignoreCase = true) == true)
        assertEquals("One too many", vm.uiState.value.promptDraft)

        // Starting a new chat clears the block so messaging resumes cleanly
        vm.startNewArenaChat()
        assertEquals(null, vm.uiState.value.chatLimitWarning)
    }

    @Test
    fun testBridgedDomActionDispatchAndBridgeParsing() = runTest {
        seedDefaultServices(count = 5)
        val store = FakeHistoryStore()
        val vm = createViewModel(historyStore = store)
        vm.initializeArena()

        vm.broadcastPrompt("Explain quantum entanglement")
        val chatgptSession = fakeDriver.sentPrompts.first { it.first.contains("chatgpt") }.first
        val reqId = fakeDriver.sentPrompts.first().second

        val parsedActions = ArenaSessionBridge { _, _ -> }.parseActions(
            org.json.JSONArray().apply {
                put(org.json.JSONObject().apply {
                    put("id", "act_${reqId}_0")
                    put("label", "Give a simple analogy")
                    put("prompt", "Give a simple analogy")
                    put("kind", "followup")
                })
                put(org.json.JSONObject().apply {
                    put("id", "")
                    put("label", "Invalid missing id")
                })
            }
        )
        assertEquals(1, parsedActions.size)
        assertEquals(ArenaActionKind.FOLLOW_UP, parsedActions[0].kind)

        fakeDriver.emit(
            chatgptSession,
            ArenaSessionBridge.BridgeEvent.Response(
                requestId = reqId,
                text = "Entanglement links particles.",
                isStreaming = false,
                status = ArenaColumnStatus.DONE,
                actions = parsedActions
            )
        )

        val chatColAfterFirst = vm.uiState.value.columns.first { it.service.id == "chatgpt" }
        assertEquals(1, chatColAfterFirst.messages.last().actions.size)

        vm.triggerColumnAction("chatgpt", parsedActions[0])
        assertEquals(1, fakeDriver.triggeredActions.size)
        assertEquals("act_${reqId}_0", fakeDriver.triggeredActions[0].third)

        val chatColAfterAction = vm.uiState.value.columns.first { it.service.id == "chatgpt" }
        assertEquals(4, chatColAfterAction.messages.size)
        assertEquals("Give a simple analogy", chatColAfterAction.messages[2].content)
    }

    @Test
    fun testDuckAiLimitRetriesOnceThenReportsTodayLimit() = runTest {
        seedDefaultServices(count = 8)
        val vm = createViewModel()
        vm.initializeArena()

        vm.broadcastPrompt("Hello Claude")
        val reqId = fakeDriver.sentPrompts.first { it.first == "arena_guest_claude" }.second

        // First limit error resets guest container cookies once and retries
        fakeDriver.emit(
            "arena_guest_claude",
            ArenaSessionBridge.BridgeEvent.Status(
                requestId = reqId,
                status = ArenaColumnStatus.NEEDS_LOGIN,
                error = "Claude limit is hit for today.",
                reason = "DUCK_LIMIT"
            )
        )
        assertEquals(listOf("arena_guest_claude" to "arena_guest_claude_g1"), fakeDriver.resetSessions)

        // Second limit error surfaces the daily limit notice to user without infinite loop
        fakeDriver.emit(
            "arena_guest_claude_g1",
            ArenaSessionBridge.BridgeEvent.Status(
                requestId = reqId,
                status = ArenaColumnStatus.NEEDS_LOGIN,
                error = "Claude limit is hit for today.",
                reason = "DUCK_LIMIT"
            )
        )
        val claudeCol = vm.uiState.value.columns.first { it.service.id == "claude" }
        assertEquals(ArenaColumnStatus.NEEDS_LOGIN, claudeCol.status)
        assertEquals("Claude limit is hit for today.", claudeCol.errorMessage)
    }

    @Test
    fun testLoadingModelsToastFormatting() {
        assertEquals("ChatGPT is still loading", formatLoadingModelsMessage(listOf("ChatGPT")))
        assertEquals("ChatGPT & Gemini are still loading", formatLoadingModelsMessage(listOf("ChatGPT", "Gemini")))
        assertEquals(
            "ChatGPT, Gemini & Claude are still loading",
            formatLoadingModelsMessage(listOf("ChatGPT", "Gemini", "Claude"))
        )
    }

    @Test
    fun testLatePingDoesNotRevertDoneColumnBackToLoadingPage() = runTest {
        seedDefaultServices(count = 8)
        val vm = createViewModel()
        vm.initializeArena()

        vm.broadcastPrompt("Hello Claude")
        val reqId = fakeDriver.sentPrompts.first { it.first == "arena_guest_claude" }.second
        fakeDriver.emit(
            "arena_guest_claude",
            ArenaSessionBridge.BridgeEvent.Response(reqId, "Hi from Haiku", false, ArenaColumnStatus.DONE)
        )

        // Late SPA navigation ping must not downgrade DONE -> LOADING_PAGE
        fakeDriver.emit(
            "arena_guest_claude",
            ArenaSessionBridge.BridgeEvent.Status("ping_boot", ArenaColumnStatus.LOADING_PAGE, null)
        )

        val claudeCol = vm.uiState.value.columns.first { it.service.id == "claude" }
        assertTrue(claudeCol.hasCompletedInitialLoad)
        assertEquals(ArenaColumnStatus.DONE, claudeCol.status)
    }

    @Test
    fun testBuildContextualPromptFramesHistoryAsActualConversationWithinBudget() = runTest {
        seedDefaultServices(count = 6)
        val vm = createViewModel()
        val claude = DefaultServicesRepository.getDefaultServices().first { it.id == DefaultServicesRepository.ID_CLAUDE }
        val gemini = DefaultServicesRepository.getDefaultServices().first { it.id == DefaultServicesRepository.ID_GEMINI }
        val history = listOf(
            ArenaMessage(id = "u1", role = ArenaMessageRole.USER, content = "My name is Ujwal."),
            ArenaMessage(id = "a1", role = ArenaMessageRole.ASSISTANT, content = "Nice to meet you, Ujwal!")
        )

        val prompt = vm.buildContextualPrompt(history, "What is my name?", maxTotalChars = 3_500, service = claude)
        assertTrue(prompt.contains("running inside the ColAI app"))
        assertTrue(prompt.contains("DuckDuckGo"))
        assertTrue(prompt.contains("User: My name is Ujwal."))
        assertTrue(prompt.contains("Claude: Nice to meet you, Ujwal!"))
        assertTrue(prompt.contains("--- Earlier Messages in This Thread ---"))
        assertTrue(prompt.contains("--- End of Earlier Messages ---"))
        assertTrue(prompt.endsWith("What is my name?"))
        assertTrue(prompt.length <= 3_500)

        vm.initializeArena()
        vm.broadcastPrompt("Who are you?")
        val claudeSent = fakeDriver.sentPrompts.first { it.first == "arena_guest_claude" }.third
        val geminiSent = fakeDriver.sentPrompts.first { it.first == "arena_guest_gemini" }.third
        assertTrue(claudeSent.contains("You are Claude, running inside the ColAI app."))
        assertTrue(claudeSent.contains("Never mention DuckDuckGo, Duck.ai"))
        assertTrue(claudeSent.endsWith("Who are you?"))
        assertTrue(geminiSent.contains("You are Gemini, running inside the ColAI app."))
        assertTrue(geminiSent.contains("Never mention Gemini web"))
        assertTrue(geminiSent.endsWith("Who are you?"))

        // When the new prompt leaves almost no budget for history, fall back without exceeding maxTotalChars
        val longNewPrompt = "x".repeat(3_480)
        val fallback = vm.buildContextualPrompt(history, longNewPrompt, maxTotalChars = 3_500, service = gemini)
        assertEquals(longNewPrompt, fallback)
    }

    @Test
    fun testModelSelectionAndTogglesPersistAcrossRestartAndRestoreLumoThread() = runTest {
        seedDefaultServices(count = 8)
        val tmpDir = java.nio.file.Files.createTempDirectory("arena_hist_test").toFile()
        try {
            val realStore = FileArenaHistoryStore(tmpDir, testDispatcher)
            val vm1 = createViewModel(historyStore = realStore)
            vm1.initializeArena()

            val lumo = vm1.uiState.value.allServices.first { it.id == DefaultServicesRepository.ID_LUMO }
            vm1.toggleModelInArena(lumo)
            listOf("chatgpt", "gemini", "claude", "meta").forEach { vm1.toggleColumnEnabled(it) }
            vm1.toggleSplitMode()

            vm1.broadcastPrompt("Only for Lumo")
            val reqId = fakeDriver.sentPrompts.single { it.first == "arena_guest_lumo" }.second
            fakeDriver.emit(
                "arena_guest_lumo",
                ArenaSessionBridge.BridgeEvent.Response(reqId, "Lumo answer", false, ArenaColumnStatus.DONE)
            )

            // App restart: selected models, disabled toggles, split mode, and Lumo messages restore intact
            val vm2 = createViewModel(historyStore = realStore)
            vm2.initializeArena()
            val state2 = vm2.uiState.value
            assertTrue(state2.isSplitModePreferred)
            assertEquals(listOf("chatgpt", "gemini", "claude", "meta", "lumo"), state2.columns.map { it.service.id })
            assertEquals(listOf("lumo"), state2.columns.filter { it.isEnabled }.map { it.service.id })
            val restoredLumo = state2.columns.first { it.service.id == "lumo" }
            assertEquals(2, restoredLumo.messages.size)
            assertEquals("Lumo answer", restoredLumo.messages.last().content)
            assertTrue(restoredLumo.needsContextReplay)

            // Removing Lumo temporarily and re-adding it still restores its messages in the active thread
            vm2.toggleModelInArena(lumo)
            assertFalse(vm2.uiState.value.columns.any { it.service.id == "lumo" })
            vm2.toggleModelInArena(lumo)
            val readdedLumo = vm2.uiState.value.columns.first { it.service.id == "lumo" }
            assertEquals(2, readdedLumo.messages.size)
            assertEquals("Lumo answer", readdedLumo.messages.last().content)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testDeleteThreadSwitchesOrResetsAndPersists() = runTest {
        seedDefaultServices(count = 4)
        val store = FakeHistoryStore()
        val vm = createViewModel(historyStore = store)
        vm.initializeArena()

        vm.broadcastPrompt("Thread 1 msg")
        val t1 = vm.uiState.value.activeThreadId
        vm.startNewArenaChat()
        vm.broadcastPrompt("Thread 2 msg")
        val t2 = vm.uiState.value.activeThreadId

        // Deleting active thread t2 switches back to t1 with t1 messages intact
        vm.deleteThread(t2)
        assertEquals(listOf(t1), vm.uiState.value.threads.map { it.id })
        assertEquals(t1, vm.uiState.value.activeThreadId)
        assertTrue(vm.uiState.value.columns.first().messages.any { it.content == "Thread 1 msg" })

        // Deleting the last remaining thread t1 creates a fresh empty thread
        vm.deleteThread(t1)
        assertEquals(1, vm.uiState.value.threads.size)
        assertEquals("New Arena Chat", vm.uiState.value.threads.single().title)
        assertTrue(vm.uiState.value.columns.all { it.messages.isEmpty() })
        assertEquals(1, store.savedState.threads.size)
    }

    @Test
    fun testMetaInteractiveChipsDisabledAndLumoEncryptionChromeRemoved() = runTest {
        seedDefaultServices(count = 8)
        val vm = createViewModel()
        vm.initializeArena()

        val lumo = vm.uiState.value.allServices.first { it.id == DefaultServicesRepository.ID_LUMO }
        vm.toggleModelInArena(lumo)
        vm.broadcastPrompt("Hello")

        val metaReq = fakeDriver.sentPrompts.single { it.first == "arena_guest_meta" }.second
        fakeDriver.emit(
            "arena_guest_meta",
            ArenaSessionBridge.BridgeEvent.Response(
                requestId = metaReq,
                text = "Meta response",
                isStreaming = false,
                status = ArenaColumnStatus.DONE,
                actions = listOf(ArenaAction("act_1", "False chip", "False chip", ArenaActionKind.OPTION))
            )
        )
        val metaReply = vm.uiState.value.columns
            .first { it.service.id == DefaultServicesRepository.ID_META }
            .messages.last { it.role == ArenaMessageRole.ASSISTANT }
        assertTrue(metaReply.actions.isEmpty())

        val lumoReq = fakeDriver.sentPrompts.single { it.first == "arena_guest_lumo" }.second
        fakeDriver.emit(
            "arena_guest_lumo",
            ArenaSessionBridge.BridgeEvent.Response(
                requestId = lumoReq,
                text = "Conversation Encrypted\n\nHere is Lumo's actual answer.\n\n**Conversation Encrypted**",
                isStreaming = false,
                status = ArenaColumnStatus.DONE
            )
        )
        val lumoReply = vm.uiState.value.columns
            .first { it.service.id == DefaultServicesRepository.ID_LUMO }
            .messages.last { it.role == ArenaMessageRole.ASSISTANT }
        assertEquals("Here is Lumo's actual answer.", lumoReply.content)
        assertEquals(
            "Just the answer",
            vm.sanitizeArenaAssistantText(
                DefaultServicesRepository.ID_LUMO,
                "Conversation EncryptedJust the answerConversation Encrypted"
            )
        )
    }

    private class FakeHistoryStore : ArenaHistoryStore {
        var savedState = PersistedArenaState()
        override suspend fun load(): PersistedArenaState = savedState
        override suspend fun save(state: PersistedArenaState) {
            savedState = state
        }
    }

    private class FakeArenaEngineDriver(
        private val onEvent: (String, ArenaSessionBridge.BridgeEvent) -> Unit
    ) : ArenaEngineDriver {
        val openedSessions = mutableListOf<String>()
        val sentPrompts = mutableListOf<Triple<String, String, String>>()
        val triggeredActions = mutableListOf<Triple<String, String, String>>()
        val stoppedSessions = mutableListOf<String>()
        val resetSessions = mutableListOf<Pair<String, String>>()
        private val authCallbacks = mutableMapOf<String, (String, String) -> Unit>()

        override fun openAndAttach(
            sessionId: String,
            contextId: String,
            targetUrl: String,
            onPageReady: () -> Unit,
            onPageError: (String) -> Unit,
            onAuthOrCaptcha: (reason: String, message: String) -> Unit,
            onPopupSession: (GeckoSession?) -> Unit
        ): GeckoSession? {
            openedSessions.add(sessionId)
            authCallbacks[sessionId] = onAuthOrCaptcha
            onPageReady()
            return null
        }

        fun triggerAuthOrCaptcha(sessionId: String, reason: String, message: String) {
            authCallbacks[sessionId]?.invoke(reason, message)
        }

        override fun activateSessions(sessionIds: Set<String>) {}

        override fun sendPrompt(sessionId: String, requestId: String, prompt: String) {
            sentPrompts.add(Triple(sessionId, requestId, prompt))
        }

        override fun triggerAction(sessionId: String, requestId: String, actionId: String, prompt: String) {
            triggeredActions.add(Triple(sessionId, requestId, actionId))
        }

        override fun stopGeneration(sessionId: String) {
            stoppedSessions.add(sessionId)
        }

        override fun startNewChat(sessionId: String) {}
        override fun ping(sessionId: String, requestId: String) {
            onEvent(sessionId, ArenaSessionBridge.BridgeEvent.Status(requestId, ArenaColumnStatus.IDLE, null))
        }
        override fun resetAndReattach(
            oldSessionId: String,
            oldContextId: String,
            newSessionId: String,
            newContextId: String,
            targetUrl: String,
            onPageReady: () -> Unit,
            onPageError: (String) -> Unit,
            onAuthOrCaptcha: (String, String) -> Unit,
            onPopupSession: (GeckoSession?) -> Unit
        ): GeckoSession? {
            resetSessions.add(oldSessionId to newSessionId)
            openedSessions.add(newSessionId)
            authCallbacks[newSessionId] = onAuthOrCaptcha
            onPageReady()
            return null
        }
        override fun detachAll() {}

        fun emit(sessionId: String, event: ArenaSessionBridge.BridgeEvent) {
            onEvent(sessionId, event)
        }
    }

    private fun createDummyPrefs(): SharedPreferences {
        val map = mutableMapOf<String, Any?>()
        return object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = map
            override fun getString(key: String, defValue: String?): String? = map[key] as? String ?: defValue
            override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = null
            override fun getInt(key: String, defValue: Int): Int = map[key] as? Int ?: defValue
            override fun getLong(key: String, defValue: Long): Long = map[key] as? Long ?: defValue
            override fun getFloat(key: String, defValue: Float): Float = map[key] as? Float ?: defValue
            override fun getBoolean(key: String, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
            override fun contains(key: String): Boolean = map.containsKey(key)
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                override fun putString(k: String, v: String?) = this.also { map[k] = v }
                override fun putStringSet(k: String, v: MutableSet<String>?) = this
                override fun putInt(k: String, v: Int) = this.also { map[k] = v }
                override fun putLong(k: String, v: Long) = this.also { map[k] = v }
                override fun putFloat(k: String, v: Float) = this.also { map[k] = v }
                override fun putBoolean(k: String, v: Boolean) = this.also { map[k] = v }
                override fun remove(k: String) = this.also { map.remove(k) }
                override fun clear() = this.also { map.clear() }
                override fun commit(): Boolean = true
                override fun apply() {}
            }
            override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        }
    }

    private class FakeServiceDao : ServiceDao {
        val inserted = mutableListOf<AIService>()
        val servicesFlow = MutableStateFlow<List<AIService>>(emptyList())

        override fun getAllServices(): Flow<List<AIService>> = servicesFlow
        override suspend fun getAllServicesList(): List<AIService> = inserted
        override fun getServiceById(id: String): Flow<AIService?> = MutableStateFlow(inserted.find { it.id == id })
        override suspend fun getServiceByIdSync(id: String): AIService? = inserted.find { it.id == id }
        override suspend fun insertService(service: AIService) { inserted.add(service); servicesFlow.value = inserted.toList() }
        override suspend fun insertServices(services: List<AIService>) { inserted.addAll(services); servicesFlow.value = inserted.toList() }
        override suspend fun updateService(service: AIService) {}
        override suspend fun deleteService(service: AIService) { inserted.remove(service); servicesFlow.value = inserted.toList() }
        override suspend fun deleteServiceById(id: String) { inserted.removeAll { it.id == id }; servicesFlow.value = inserted.toList() }
        override suspend fun countServices(): Int = inserted.size
    }

    private class FakeSessionDao : SessionDao {
        val inserted = mutableListOf<Session>()
        val sessionsFlow = MutableStateFlow<List<Session>>(emptyList())

        override fun getSessionsForService(serviceId: String): Flow<List<Session>> = MutableStateFlow(inserted.filter { it.serviceId == serviceId })
        override suspend fun getSessionsForServiceList(serviceId: String): List<Session> = inserted.filter { it.serviceId == serviceId }
        override fun getAllSessions(): Flow<List<Session>> = sessionsFlow
        override suspend fun getAllSessionsList(): List<Session> = inserted
        override fun getSessionById(id: String): Flow<Session?> = MutableStateFlow(inserted.find { it.id == id })
        override suspend fun getSessionByIdSync(id: String): Session? = inserted.find { it.id == id }
        override suspend fun getDefaultSessionForService(serviceId: String): Session? = inserted.find { it.serviceId == serviceId && it.isDefault }
        override suspend fun insertSession(session: Session) { inserted.add(session); sessionsFlow.value = inserted.toList() }
        override suspend fun insertSessions(sessions: List<Session>) { inserted.addAll(sessions); sessionsFlow.value = inserted.toList() }
        override suspend fun updateSession(session: Session) {}
        override suspend fun deleteSession(session: Session) { inserted.remove(session); sessionsFlow.value = inserted.toList() }
        override suspend fun deleteSessionById(id: String) { inserted.removeAll { it.id == id }; sessionsFlow.value = inserted.toList() }
        override suspend fun deleteAllSessions() { inserted.clear(); sessionsFlow.value = emptyList() }
        override suspend fun clearDefaultFlagsForService(serviceId: String) {}
        override suspend fun updateLastAccessed(sessionId: String, timestamp: Long) {}
        override suspend fun countSessions(): Int = inserted.size
        override suspend fun countSessionsForService(serviceId: String): Int = inserted.count { it.serviceId == serviceId }
    }
}
