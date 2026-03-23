package com.example.wallart.presentation.slideshow

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.wallart.domain.model.Artwork
import kotlinx.coroutines.launch

@Composable
fun SlideshowScreen(
    onSettingsClick: () -> Unit = {},
    viewModel: SlideshowViewModel = hiltViewModel(),
) {
    val currentArtwork by viewModel.currentArtwork.collectAsStateWithLifecycle()
    val showMetadata  by viewModel.showMetadata.collectAsStateWithLifecycle()
    val pixelShift    by viewModel.pixelShift.collectAsStateWithLifecycle()
    val intervalMin   by viewModel.intervalMinutes.collectAsStateWithLifecycle()
    val isLoading     by viewModel.isLoading.collectAsStateWithLifecycle()

    // Image rotation timer — resets when the interval changes
    LaunchedEffect(intervalMin) {
        while (true) {
            kotlinx.coroutines.delay(intervalMin * 60_000L)
            viewModel.nextArtwork()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyUp) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionCenter -> { viewModel.toggleMetadata(); true }
                    Key.Menu            -> { onSettingsClick(); true }
                    Key.DirectionRight  -> { viewModel.nextArtwork(); true }
                    else                -> false
                }
            },
    ) {
        // Crossfade between artworks so transitions look polished
        Crossfade(
            targetState = currentArtwork,
            animationSpec = tween(durationMillis = 1_500),
            label = "artwork_crossfade",
        ) { artwork ->
            if (artwork != null) {
                ArtworkImage(
                    artwork = artwork,
                    pixelShift = pixelShift,
                    intervalMs = intervalMin * 60_000L,
                )
            }
        }

        // Metadata overlay (bottom strip)
        AnimatedVisibility(
            visible = showMetadata && currentArtwork != null,
            enter = fadeIn(tween(400)),
            exit  = fadeOut(tween(400)),
            modifier = Modifier.align(Alignment.BottomStart),
        ) {
            currentArtwork?.let { MetadataOverlay(it) }
        }

        // Loading indicator while the first image is being fetched
        if (isLoading || currentArtwork == null) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

// ── Sub-composables ────────────────────────────────────────────────────────────

@Composable
private fun ArtworkImage(
    artwork: Artwork,
    pixelShift: IntOffset,
    intervalMs: Long,
) {
    val kenBurnsScale  = remember { Animatable(1f) }
    val kenBurnsTransX = remember { Animatable(0f) }
    val kenBurnsTransY = remember { Animatable(0f) }

    // Restart Ken Burns animation whenever the artwork (or its interval) changes
    LaunchedEffect(artwork.id, intervalMs) {
        kenBurnsScale.snapTo(1f)
        kenBurnsTransX.snapTo(0f)
        kenBurnsTransY.snapTo(0f)

        val duration = intervalMs.coerceIn(5_000L, 30 * 60_000L).toInt()
        val dirX = if ((0..1).random() == 0) 1f else -1f
        val dirY = if ((0..1).random() == 0) 1f else -1f
        launch { kenBurnsScale.animateTo(1.06f, tween(duration, easing = LinearEasing)) }
        launch { kenBurnsTransX.animateTo(40f * dirX, tween(duration, easing = LinearEasing)) }
        launch { kenBurnsTransY.animateTo(20f * dirY, tween(duration, easing = LinearEasing)) }
    }

    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(artwork.imageUrl)
            .crossfade(true)
            .build(),
        contentDescription = artwork.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = kenBurnsScale.value
                scaleY = kenBurnsScale.value
                translationX = kenBurnsTransX.value + pixelShift.x
                translationY = kenBurnsTransY.value + pixelShift.y
            },
    )
}

@Composable
private fun MetadataOverlay(artwork: Artwork) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(horizontal = 48.dp, vertical = 20.dp),
    ) {
        Text(
            text = artwork.title,
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
        )
        if (artwork.artist.isNotBlank()) {
            Text(
                text = artwork.artist,
                color = Color.White.copy(alpha = 0.80f),
                fontSize = 20.sp,
            )
        }
        if (artwork.year.isNotBlank()) {
            Text(
                text = artwork.year,
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 15.sp,
            )
        }
        Text(
            text = artwork.source,
            color = Color.White.copy(alpha = 0.35f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
