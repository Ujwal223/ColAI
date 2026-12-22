package com.ujwal.colai.feature.arena

import com.ujwal.colai.core.model.AIService
import com.ujwal.colai.core.model.Session
import org.mozilla.geckoview.GeckoSession

enum class ArenaColumnStatus {
    IDLE,
    LOADING_PAGE,
    DISPATCHING,
    STREAMING,
    DONE,
    NEEDS_LOGIN,
    ERROR
}

enum class ArenaMessageRole {
    USER,
    ASSISTANT
}

enum class ArenaActionKind {
    FOLLOW_UP,
    OPTION
}

data class ArenaAction(
    val id: String,
    val label: String,
    val prompt: String = label,
    val kind: ArenaActionKind = ArenaActionKind.FOLLOW_UP
)

data class ArenaMessage(
    val id: String,
    val role: ArenaMessageRole,
    val content: String,
    val isStreaming: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val actions: List<ArenaAction> = emptyList()
)

/**
 * State for a single AI column inside Arena Mode (similar to AI Fiesta's per-model column).
 */
data class ArenaColumnState(
    val service: AIService,
    val session: Session,
    val availableSessions: List<Session> = emptyList(),
    val isEnabled: Boolean = true,
    val hasCompletedInitialLoad: Boolean = false,
    val status: ArenaColumnStatus = ArenaColumnStatus.LOADING_PAGE,
    val messages: List<ArenaMessage> = emptyList(),
    val errorMessage: String? = null,
    val geckoSession: GeckoSession? = null,
    val activeRequestId: String? = null,
    val guestTurnCount: Int = 0,
    val contextGeneration: Int = 0,
    val needsContextReplay: Boolean = false
)

data class ArenaThreadSummary(
    val id: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class ArenaUiState(
    val columns: List<ArenaColumnState> = emptyList(),
    val allServices: List<AIService> = emptyList(),
    val sessionsByService: Map<String, List<Session>> = emptyMap(),
    val threads: List<ArenaThreadSummary> = emptyList(),
    val activeThreadId: String = "default",
    val promptDraft: String = "",
    val isSplitModePreferred: Boolean = false,
    val focusedColumnIndex: Int = 0,
    val isModelPickerVisible: Boolean = false,
    val isInitializing: Boolean = true,
    val livePreviewServiceId: String? = null,
    val livePopupGeckoSession: GeckoSession? = null,
    val passExpiresAtMs: Long = 0L,
    val chatLimitWarning: String? = null
) {
    val isAnyStreaming: Boolean
        get() = columns.any {
            it.isEnabled && (it.status == ArenaColumnStatus.STREAMING || it.status == ArenaColumnStatus.DISPATCHING)
        }
}
