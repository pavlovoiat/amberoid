package com.pavo.amberoid.viewmodel.module

import com.pavo.amberoid.service.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class SleepTimerManager(
    private val scope: CoroutineScope
) {
    private val _sleepTimerText = MutableStateFlow("Off")
    val sleepTimerText: StateFlow<String> = _sleepTimerText.asStateFlow()

    init {
        scope.launch {
            while (true) {
                val service = PlaybackService.getInstance()
                if (service != null) {
                    service.sleepTimerText.collectLatest { text ->
                        _sleepTimerText.value = text
                    }
                } else {
                    _sleepTimerText.value = "Off"
                }
                delay(500)
            }
        }
    }

    fun setSleepTimer(minutes: Int) {
        PlaybackService.getInstance()?.setSleepTimer(minutes)
    }
}
