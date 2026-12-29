package com.example.overlay

import com.example.data.local.ChatMessageEntity
import com.example.data.model.AssistantStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared in-process state bridge syncing the active chat session,
 * status, and running transcript between MainActivity and FloatingBubbleService.
 */
object SessionBridge {

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _status = MutableStateFlow(AssistantStatus.READY)
    val status: StateFlow<AssistantStatus> = _status.asStateFlow()

    private val _activeModelLabel = MutableStateFlow("No model selected")
    val activeModelLabel: StateFlow<String> = _activeModelLabel.asStateFlow()

    private val _isBubbleRunning = MutableStateFlow(false)
    val isBubbleRunning: StateFlow<Boolean> = _isBubbleRunning.asStateFlow()

    private val _recentMessages = MutableStateFlow<List<ChatMessageEntity>>(emptyList())
    val recentMessages: StateFlow<List<ChatMessageEntity>> = _recentMessages.asStateFlow()

    fun setActiveSessionId(id: String?) {
        _activeSessionId.value = id
    }

    fun setStatus(status: AssistantStatus) {
        _status.value = status
    }

    fun setActiveModelLabel(label: String) {
        _activeModelLabel.value = label
    }

    fun setBubbleRunning(running: Boolean) {
        _isBubbleRunning.value = running
    }

    fun setRecentMessages(messages: List<ChatMessageEntity>) {
        _recentMessages.value = messages.takeLast(12)
    }
}
