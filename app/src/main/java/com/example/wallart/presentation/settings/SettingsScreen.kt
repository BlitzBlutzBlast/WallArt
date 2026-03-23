package com.example.wallart.presentation.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF111111))
            .onKeyEvent { event ->
                if (event.key == Key.Back && event.type == KeyEventType.KeyUp) {
                    onBack(); true
                } else false
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 80.dp, vertical = 48.dp),
        ) {
            Text(
                text = "Settings",
                color = Color.White,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(32.dp))

            SettingsRow(
                label = "Change artwork every",
                value = "${settings.intervalMinutes} min",
                onSelect = viewModel::cycleInterval,
            )
            SettingsRow(
                label = "Metadata overlay",
                value = if (settings.overlayEnabled) "On" else "Off",
                onSelect = viewModel::toggleOverlay,
            )
            SettingsRow(
                label = "Auto-dim",
                value = if (settings.autoDim) "On" else "Off",
                onSelect = viewModel::toggleAutoDim,
            )
            SettingsRow(
                label = "Image source",
                value = settings.source,
                onSelect = viewModel::cycleSource,
            )
        }
    }
}

@Composable
private fun SettingsRow(
    label: String,
    value: String,
    onSelect: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    var isFocused = remember { androidx.compose.runtime.mutableStateOf(false) }

    val bgColor by animateColorAsState(
        targetValue = if (isFocused.value) Color(0xFF2A2A2A) else Color.Transparent,
        label = "rowBg",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(bgColor, RoundedCornerShape(8.dp))
            .focusRequester(focusRequester)
            .onFocusChanged { isFocused.value = it.isFocused }
            .focusable()
            .onKeyEvent { event ->
                if (event.key == Key.DirectionCenter && event.type == KeyEventType.KeyUp) {
                    onSelect(); true
                } else false
            }
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White, fontSize = 20.sp)
        Text(
            text = value,
            color = if (isFocused.value) Color(0xFFFFCC00) else Color(0xFFAAAAAA),
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
