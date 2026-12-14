package com.kmail.thekami.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import com.kmail.thekami.data.prefs.AppIcon

/** Render the actual adaptive drawable so the system applies its central 72dp crop and icon mask. */
@Composable
internal fun AppIconArtwork(icon: AppIcon, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(context, icon) {
        checkNotNull(context.getDrawable(icon.artwork)).toBitmap(144, 144).asImageBitmap()
    }
    Image(bitmap, contentDescription = null, modifier = modifier)
}
