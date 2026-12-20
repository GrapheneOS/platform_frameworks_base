package com.android.systemui.cocoon.model

import com.android.systemui.cocoon.events.model.CocoonEvent

data class CocoonUiState(
    val events: List<CocoonEvent> = emptyList(),
    val islandState: CocoonState = CocoonState.HIDDEN,
    val pinnedEventIndex: Int = 0,
    val manuallyHidden: Boolean = false,
    val forceVisible: Boolean = false,
    val notificationAlert: CocoonEvent.Notification? = null,
) {

    val shouldShow: Boolean
        get() = islandState == CocoonState.CHIP || notificationAlert != null

    val isChip: Boolean
        get() = islandState == CocoonState.CHIP

    val topEvent: CocoonEvent?
        get() = events.getOrNull(pinnedEventIndex) ?: events.firstOrNull()

    val activeEvents: List<CocoonEvent>
        get() = events.filter { it !is CocoonEvent.Notification }
}
