package com.android.systemui.cocoon.data.source

import com.android.systemui.cocoon.events.model.CocoonEvent
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.flashlight.domain.interactor.FlashlightInteractor
import com.android.systemui.flashlight.flags.FlashlightStrength
import com.android.systemui.flashlight.shared.model.FlashlightModel
import com.android.systemui.statusbar.policy.FlashlightController
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@SysUISingleton
class TorchCocoonManager
@Inject
constructor(
    @Application private val scope: CoroutineScope,
    private val flashlightController: FlashlightController,
    private val flashlightInteractor: FlashlightInteractor,
) {
    private val _torchEvent = MutableStateFlow<CocoonEvent.Torch?>(null)
    val torchEvent: StateFlow<CocoonEvent.Torch?> = _torchEvent.asStateFlow()

    @Volatile private var listening = false
    private var levelJob: Job? = null
    private var isRetainingOffFromSlider = false

    val isEnabled: Boolean
        get() = flashlightController.isEnabled

    private val listener =
        object : FlashlightController.FlashlightListener {
            override fun onFlashlightChanged(enabled: Boolean) {
                if (!listening) return
                if (enabled) {
                    isRetainingOffFromSlider = false
                    _torchEvent.value = CocoonEvent.Torch()
                    startLevelObserver()
                } else {
                    if (isRetainingOffFromSlider) {
                    } else {
                        clear()
                    }
                }
            }

            override fun onFlashlightError() {
                if (!listening) return
                clear()
            }

            override fun onFlashlightAvailabilityChanged(available: Boolean) {
                if (!listening) return
                if (!available) {
                    clear()
                }
            }

        }

    private fun startLevelObserver() {
        if (!listening || !FlashlightStrength.isEnabled || levelJob?.isActive == true) return
        levelJob?.cancel()
        levelJob =
            scope.launch {
                flashlightInteractor.state.collect { model ->
                    if (!listening) return@collect
                    when (model) {
                        is FlashlightModel.Available.Level -> {
                            if (model.enabled) {
                                _torchEvent.value =
                                    CocoonEvent.Torch(level = model.level, maxLevel = model.max)
                            } else {
                                if (isRetainingOffFromSlider) {
                                    _torchEvent.value =
                                        CocoonEvent.Torch(level = 0, maxLevel = model.max)
                                } else {
                                    _torchEvent.value = null
                                }
                            }
                        }
                        is FlashlightModel.Available.Binary -> {
                            _torchEvent.value =
                                if (model.enabled) CocoonEvent.Torch() else null
                        }
                        is FlashlightModel.Unavailable -> {
                            _torchEvent.value = null
                        }
                    }
                }
            }
    }

    private fun stopLevelObserver() {
        levelJob?.cancel()
        levelJob = null
    }

    fun startListening() {
        if (listening) return
        listening = true
        flashlightController.addCallback(listener)
        if (flashlightController.isEnabled) {
            isRetainingOffFromSlider = false
            _torchEvent.value = CocoonEvent.Torch()
            startLevelObserver()
        }
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        flashlightController.removeCallback(listener)
        stopLevelObserver()
        isRetainingOffFromSlider = false
        _torchEvent.value = null
    }

    fun clear() {
        isRetainingOffFromSlider = false
        stopLevelObserver()
        _torchEvent.value = null
    }

    fun toggleTorch() {
        isRetainingOffFromSlider = false
        val enabled = !flashlightController.isEnabled
        if (FlashlightStrength.isEnabled) {
            flashlightInteractor.setEnabled(enabled)
        } else {
            flashlightController.setFlashlight(enabled)
        }
    }

    fun setLevel(level: Int) {
        if (FlashlightStrength.isEnabled) {
            setSliderLevel(level, persist = true)
        }
    }

    fun setLevelTemporary(level: Int) {
        if (FlashlightStrength.isEnabled) {
            setSliderLevel(level, persist = false)
        }
    }

    private fun setSliderLevel(level: Int, persist: Boolean) {
        if (level == 0) {
            isRetainingOffFromSlider = true
            flashlightInteractor.setEnabled(false)
            return
        }

        isRetainingOffFromSlider = false
        if (shouldEnableTorchForCurrentLevel(level)) {
            flashlightInteractor.setEnabled(true)
        } else if (persist) {
            flashlightInteractor.setLevel(level)
        } else {
            flashlightInteractor.setTemporaryLevel(level)
        }
    }

    private fun shouldEnableTorchForCurrentLevel(level: Int): Boolean {
        if (flashlightController.isEnabled) return false
        val currentLevel =
            (flashlightInteractor.state.value as? FlashlightModel.Available.Level)?.level
                ?: return false
        return currentLevel == level
    }
}
