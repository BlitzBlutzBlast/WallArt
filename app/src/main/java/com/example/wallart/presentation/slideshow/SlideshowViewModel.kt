package com.example.wallart.presentation.slideshow

import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wallart.data.prefs.AppPreferences
import com.example.wallart.domain.model.Artwork
import com.example.wallart.domain.usecase.GetNextArtworkUseCase
import com.example.wallart.domain.usecase.SyncArtworkCacheUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class SlideshowViewModel @Inject constructor(
    private val getNextArtwork: GetNextArtworkUseCase,
    private val syncArtwork: SyncArtworkCacheUseCase,
    prefs: AppPreferences,
) : ViewModel() {

    // ── Settings exposed to the screen ────────────────────────────────────────

    val intervalMinutes: StateFlow<Int> = prefs.intervalMinutes
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences.DEFAULT_INTERVAL)

    val overlayEnabled: StateFlow<Boolean> = prefs.overlayEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val autoDim: StateFlow<Boolean> = prefs.autoDim
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    // ── Slideshow state ───────────────────────────────────────────────────────

    private val _currentArtwork = MutableStateFlow<Artwork?>(null)
    val currentArtwork: StateFlow<Artwork?> = _currentArtwork.asStateFlow()

    private val _showMetadata = MutableStateFlow(false)
    val showMetadata: StateFlow<Boolean> = _showMetadata.asStateFlow()

    /** Applied as a pixel offset to the image to shift the burn-in footprint. */
    private val _pixelShift = MutableStateFlow(IntOffset.Zero)
    val pixelShift: StateFlow<IntOffset> = _pixelShift.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private var artworkList: List<Artwork> = emptyList()
    private var artworkIndex = 0

    init {
        loadArtworks()
        startPixelShiftTimer()
    }

    // ── Public actions ────────────────────────────────────────────────────────

    fun nextArtwork() {
        if (artworkList.isEmpty()) return
        artworkIndex = (artworkIndex + 1) % artworkList.size
        _currentArtwork.value = artworkList[artworkIndex]
        _pixelShift.value = IntOffset.Zero // reset on new image
    }

    fun toggleMetadata() {
        _showMetadata.value = !_showMetadata.value
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun loadArtworks() {
        viewModelScope.launch {
            // Sync if cache is empty or too small
            if (syncArtwork.needsSync()) {
                syncArtwork()
            }
            _isLoading.value = false

            // Observe the DB stream; re-shuffle and advance index when list changes
            getNextArtwork.artworkFlow().collect { list ->
                val shuffled = list.shuffled()
                artworkList = shuffled
                if (_currentArtwork.value == null && shuffled.isNotEmpty()) {
                    _currentArtwork.value = shuffled[0]
                }
            }
        }
    }

    private fun startPixelShiftTimer() {
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(PIXEL_SHIFT_INTERVAL_MS)
                _pixelShift.value = IntOffset(
                    x = Random.nextInt(-PIXEL_SHIFT_MAX, PIXEL_SHIFT_MAX),
                    y = Random.nextInt(-PIXEL_SHIFT_MAX / 2, PIXEL_SHIFT_MAX / 2),
                )
            }
        }
    }

    companion object {
        private const val PIXEL_SHIFT_INTERVAL_MS = 5 * 60 * 1000L // 5 minutes
        private const val PIXEL_SHIFT_MAX = 22 // dp
    }
}
