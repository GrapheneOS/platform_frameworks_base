package com.android.systemui.dynamicbar.events.data.source

import com.android.systemui.dynamicbar.events.model.IslandEvent
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** GraphiumOS has no source of sports scores or recognized songs, so both stay empty. */
open class SmartspaceIslandManager @Inject constructor() {
    val sportsEvents: StateFlow<List<IslandEvent.Sports>> = MutableStateFlow(emptyList())
    val nowPlayingEvent: StateFlow<IslandEvent.NowPlaying?> = MutableStateFlow(null)

    fun startListening() {}

    fun stopListening() {}

    fun clearSportsEvent(key: String) {}
}
