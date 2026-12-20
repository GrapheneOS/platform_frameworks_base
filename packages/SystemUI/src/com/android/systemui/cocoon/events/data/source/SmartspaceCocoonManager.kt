package com.android.systemui.cocoon.events.data.source

import com.android.systemui.cocoon.events.model.CocoonEvent
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** GraphiumOS has no source of sports scores or recognized songs, so both stay empty. */
open class SmartspaceCocoonManager @Inject constructor() {
    val sportsEvents: StateFlow<List<CocoonEvent.Sports>> = MutableStateFlow(emptyList())
    val nowPlayingEvent: StateFlow<CocoonEvent.NowPlaying?> = MutableStateFlow(null)

    fun startListening() {}

    fun stopListening() {}

    fun clearSportsEvent(key: String) {}
}
