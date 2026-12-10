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
import kotlinx.coroutines.delay

/** Hold a reference and call [flash] to clear ghosting; place [FullRefreshFlash] last in the layout. */
class FlashController {
    internal var requests by mutableIntStateOf(0)
    fun flash() { requests++ }
}

/** Black frames long enough for the panel to pick them up; the A5X needs roughly two frames. */
private const val FLASH_MILLIS = 120L

@Composable
fun FullRefreshFlash(controller: FlashController, modifier: Modifier = Modifier) {
    var showing by remember { mutableStateOf(false) }
    LaunchedEffect(controller.requests) {
        if (controller.requests == 0) return@LaunchedEffect
        showing = true
        delay(FLASH_MILLIS)
        showing = false
    }
    if (showing) Box(modifier.fillMaxSize().background(Color.Black))
}
