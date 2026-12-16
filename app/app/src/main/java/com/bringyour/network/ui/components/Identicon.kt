package com.bringyour.network.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.bringyour.network.ui.theme.TextPrimary

/**
 * The one component that renders an identity key identicon.
 *
 * The raster is the canonical square png from the SDK
 * (`PostQuantumIdentityViewController.getIdenticonPng`), pre-resampled at 2x
 * the dp size for crispness, so no view-side interpolation adjustment is
 * wanted. The composable just sizes it and clips the corners with the
 * standard slight rounding (proportional to size, consistent everywhere
 * identicons appear).
 *
 * Callers hold the bitmap in their view model
 * (`PostQuantumIdentityViewModel.identicon`), which the controller renders
 * and the view model decodes off the main thread -- never render or decode
 * per composition, nor on the main thread.
 */
@Composable
fun Identicon(
    image: ImageBitmap?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size / 6))
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
        } else {
            // key or raster not available yet: a quiet placeholder with the
            // same footprint, so the layout does not jump when it loads
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(TextPrimary.copy(alpha = 0.15f))
            )
        }
    }
}

/**
 * Decode a canonical identicon png (the controller's raster). Off the main
 * thread only: the view model runs it on a background dispatcher.
 */
fun decodeIdenticonPng(png: ByteArray): ImageBitmap? {
    return try {
        BitmapFactory.decodeByteArray(png, 0, png.size)?.asImageBitmap()
    } catch (e: Exception) {
        null
    }
}
