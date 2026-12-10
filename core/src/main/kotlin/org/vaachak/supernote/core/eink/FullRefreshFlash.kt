package org.vaachak.supernote.core.eink

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay

/**
 * Hold a reference and call [flash] to clear ghosting; place [FullRefreshFlash] last in the layout.
 * Uses the Supernote firmware refresh when it is there, else one black frame.
 */
class FlashController {
    internal var requests by mutableIntStateOf(0)
    fun flash() { requests++ }
}

/** Black frames long enough for the panel to pick them up; the A5X needs roughly two frames. */
private const val FLASH_MILLIS = 120L
private const val SETTLE_MILLIS = 80L

@Composable
fun FullRefreshFlash(controller: FlashController, modifier: Modifier = Modifier) {
    var showing by remember { mutableStateOf(false) }
    val context = LocalView.current.context
    LaunchedEffect(controller.requests) {
        if (controller.requests == 0) return@LaunchedEffect
        // Let the new page reach the panel first, then ask the firmware for a full update.
        delay(SETTLE_MILLIS)
        if (SupernotePanel.requestFullRefresh(context)) return@LaunchedEffect
        showing = true
        delay(FLASH_MILLIS)
        showing = false
    }
    if (showing) Box(modifier.fillMaxSize().background(Color.Black))
}
