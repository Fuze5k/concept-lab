package dev.conceptlab.core

enum class Screen { LIBRARY, VIEWER, LIVE }

sealed interface LiveState {
    data object Idle : LiveState
    data class Working(val topic: String) : LiveState
    data class Failed(val message: String) : LiveState
}

/** Everything the panels and the 3D scene read. Immutable: the UI never edits it, it sends [Event]s. */
data class UiState(
    val screen: Screen = Screen.LIBRARY,
    val scene: ConceptScene? = null,
    val step: Int = 0,
    val selectedPart: String? = null,
    val live: LiveState = LiveState.Idle,
) {
    val currentStep: Step? get() = scene?.steps?.getOrNull(step)
    val canPrev: Boolean get() = step > 0
    val canNext: Boolean get() = scene != null && step < scene.steps.lastIndex
}

sealed interface Event {
    data class Open(val scene: ConceptScene) : Event
    data object Back : Event
    data object Next : Event
    data object Prev : Event
    data class GoTo(val step: Int) : Event
    /** [partId] null clears the selection. Ids come from 3D hit tests, so an unknown id is a bug, not user error. */
    data class SelectPart(val partId: String?) : Event
    data object ShowLive : Event
    data class LiveStarted(val topic: String) : Event
    data class LiveSucceeded(val scene: ConceptScene) : Event
    data class LiveFailed(val message: String) : Event
}

object Reducer {
    fun reduce(s: UiState, e: Event): UiState = when (e) {
        is Event.Open -> UiState(screen = Screen.VIEWER, scene = e.scene)
        Event.Back -> when (s.screen) {
            Screen.VIEWER -> s.copy(screen = Screen.LIBRARY, scene = null, step = 0, selectedPart = null)
            Screen.LIVE -> s.copy(screen = Screen.LIBRARY, live = LiveState.Idle)
            Screen.LIBRARY -> s
        }
        Event.Next -> if (s.canNext) s.copy(step = s.step + 1, selectedPart = null) else s
        Event.Prev -> if (s.canPrev) s.copy(step = s.step - 1, selectedPart = null) else s
        is Event.GoTo -> {
            val scene = requireNotNull(s.scene) { "GoTo without an open scene" }
            require(e.step in scene.steps.indices) { "step ${e.step} out of range" }
            s.copy(step = e.step, selectedPart = null)
        }
        is Event.SelectPart -> {
            val scene = requireNotNull(s.scene) { "SelectPart without an open scene" }
            require(e.partId == null || scene.parts.any { it.id == e.partId }) { "unknown part '${e.partId}'" }
            s.copy(selectedPart = if (e.partId == s.selectedPart) null else e.partId)
        }
        Event.ShowLive -> s.copy(screen = Screen.LIVE, live = LiveState.Idle)
        is Event.LiveStarted -> s.copy(live = LiveState.Working(e.topic))
        // A result that arrives after the user left the live screen is dropped, never shown over what they are doing now.
        is Event.LiveSucceeded -> if (s.live is LiveState.Working) UiState(screen = Screen.VIEWER, scene = e.scene) else s
        is Event.LiveFailed -> if (s.live is LiveState.Working) s.copy(live = LiveState.Failed(e.message)) else s
    }
}
