package com.example.wallart.screensaver

import android.service.dreams.DreamService
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.wallart.data.prefs.AppPreferences
import com.example.wallart.data.repository.ArtRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

@AndroidEntryPoint
class WallArtDreamService : DreamService() {

    @Inject lateinit var artRepository: ArtRepository
    @Inject lateinit var prefs: AppPreferences

    private val lifecycleOwner = ServiceLifecycleOwner()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFullscreen = true
        isInteractive = false
        lifecycleOwner.onCreate()
        lifecycleOwner.onStart()
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        lifecycleOwner.onResume()

        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            // DreamService is not a ViewModelStoreOwner so no setViewTreeViewModelStoreOwner here

            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    DreamSlideshowContent(
                        artRepository = artRepository,
                        prefs = prefs,
                    )
                }
            }
        }
        setContentView(composeView)
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        lifecycleOwner.onPause()
        lifecycleOwner.onStop()
    }

    override fun onDetachedFromWindow() {
        lifecycleOwner.onDestroy()
        super.onDetachedFromWindow()
    }
}

// ── Dream slideshow content (no ViewModel — state managed directly) ────────────

@androidx.compose.runtime.Composable
private fun DreamSlideshowContent(
    artRepository: ArtRepository,
    prefs: AppPreferences,
) {
    val artworks    by artRepository.artworkStream().collectAsState(initial = emptyList())
    val intervalMin by prefs.intervalMinutes.collectAsState(initial = AppPreferences.DEFAULT_INTERVAL)

    val shuffled    = remember(artworks) { artworks.shuffled() }
    var index       by remember { mutableIntStateOf(0) }
    val artwork     = shuffled.getOrNull(index)

    // Image rotation
    LaunchedEffect(intervalMin) {
        while (true) {
            delay(intervalMin * 60_000L)
            if (shuffled.isNotEmpty()) index = (index + 1) % shuffled.size
        }
    }

    // Pixel shift
    var shiftX by remember { mutableIntStateOf(0) }
    var shiftY by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5 * 60_000L)
            shiftX = Random.nextInt(-22, 22)
            shiftY = Random.nextInt(-12, 12)
        }
    }

    // Ken Burns
    val scale  = remember { Animatable(1f) }
    val transX = remember { Animatable(0f) }
    val transY = remember { Animatable(0f) }

    LaunchedEffect(artwork?.id, intervalMin) {
        scale.snapTo(1f); transX.snapTo(0f); transY.snapTo(0f)
        val duration = (intervalMin * 60_000L).coerceIn(5_000L, 30 * 60_000L).toInt()
        launch { scale.animateTo(1.06f,  tween(duration, easing = LinearEasing)) }
        launch { transX.animateTo(40f,   tween(duration, easing = LinearEasing)) }
        launch { transY.animateTo(20f,   tween(duration, easing = LinearEasing)) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (artwork != null) {
            AsyncImage(
                model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                    .data(artwork.imageUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale.value; scaleY = scale.value
                        translationX = transX.value + shiftX
                        translationY = transY.value + shiftY
                    },
            )
        } else {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.4f),
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
