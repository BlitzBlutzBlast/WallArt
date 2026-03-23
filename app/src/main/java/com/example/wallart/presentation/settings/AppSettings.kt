package com.example.wallart.presentation.settings

data class AppSettings(
    val intervalMinutes: Int = 10,
    val overlayEnabled: Boolean = false,
    val autoDim: Boolean = true,
    val source: String = "AIC",
)
