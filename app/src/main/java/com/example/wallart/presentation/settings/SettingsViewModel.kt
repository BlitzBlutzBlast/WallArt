package com.example.wallart.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wallart.data.prefs.AppPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs: AppPreferences,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = combine(
        prefs.intervalMinutes,
        prefs.overlayEnabled,
        prefs.autoDim,
        prefs.source,
    ) { interval, overlay, dim, source ->
        AppSettings(interval, overlay, dim, source)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun cycleInterval() {
        viewModelScope.launch {
            val options = AppPreferences.INTERVAL_OPTIONS
            val current = settings.value.intervalMinutes
            val next = options[(options.indexOf(current).takeIf { it >= 0 }?.plus(1) ?: 0) % options.size]
            prefs.setIntervalMinutes(next)
        }
    }

    fun toggleOverlay() {
        viewModelScope.launch { prefs.setOverlayEnabled(!settings.value.overlayEnabled) }
    }

    fun toggleAutoDim() {
        viewModelScope.launch { prefs.setAutoDim(!settings.value.autoDim) }
    }

    fun cycleSource() {
        viewModelScope.launch {
            val next = when (settings.value.source) {
                "AIC"  -> "MET"
                "MET"  -> "BOTH"
                else   -> "AIC"
            }
            prefs.setSource(next)
        }
    }
}
