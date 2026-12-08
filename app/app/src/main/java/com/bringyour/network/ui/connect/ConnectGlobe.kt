package com.bringyour.network.ui.connect

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// The connect button's globe while it connects: the stepped shape's wash and
// the grid's two lines, the equator and a meridian, on the 256 unit viewport
// of the connect shape. Its colors are the theme's (ConnectGlobeWash,
// ConnectGridLine): 4% white and the page's #101010 in the dark theme, 4% ink
// and the light grey #C9CCD1 in the light one, so no drawable repeats them
// (light theme review, 2026-12-07). connector_qr_glyph.xml draws these paths.

private const val GLOBE_SHAPE = "M240,64C231.16,64 224,56.84 224,48C224,39.16 216.84,32 208,32C199.16,32 192,24.84 192,16C192,7.16 184.84,0 176,0H80C71.16,0 64,7.16 64,16C64,24.84 56.84,32 48,32C39.16,32 32,39.16 32,48C32,56.84 24.84,64 16,64C7.16,64 0,71.16 0,80V176C0,184.84 7.16,192 16,192C24.84,192 32,199.16 32,208C32,216.84 39.16,224 48,224C56.84,224 64,231.16 64,240C64,248.84 71.16,256 80,256H176C184.84,256 192,248.84 192,240C192,231.16 199.16,224 208,224C216.84,224 224,216.84 224,208C224,199.16 231.16,192 240,192C248.84,192 256,184.84 256,176V80C256,71.16 248.84,64 240,64Z"
private const val GLOBE_EQUATOR = "M0,127L256,127"
private const val GLOBE_MERIDIAN = "M180,128C180,163.25 174.14,195.11 164.7,218.13C159.98,229.64 154.38,238.89 148.22,245.24C142.06,251.6 135.4,255 128.5,255C121.61,255 114.94,251.6 108.78,245.24C102.62,238.89 97.02,229.64 92.3,218.13C82.86,195.11 77,163.25 77,128C77,92.75 82.86,60.89 92.3,37.87C97.02,26.36 102.62,17.11 108.78,10.76C114.94,4.4 121.61,1 128.5,1C135.4,1 142.06,4.4 148.22,10.76C154.38,17.11 159.98,26.36 164.7,37.87C174.14,60.89 180,92.75 180,128Z"

/** The globe in the theme's [wash] and grid [line] colors. */
fun connectGlobe(wash: Color, line: Color): ImageVector =
    ImageVector.Builder(
        name = "ConnectGlobe",
        defaultWidth = 256.dp,
        defaultHeight = 256.dp,
        viewportWidth = 256f,
        viewportHeight = 256f,
    ).apply {
        addPath(pathData = addPathNodes(GLOBE_SHAPE), fill = SolidColor(wash))
        addPath(pathData = addPathNodes(GLOBE_EQUATOR), stroke = SolidColor(line), strokeLineWidth = 2f)
        addPath(pathData = addPathNodes(GLOBE_MERIDIAN), stroke = SolidColor(line), strokeLineWidth = 2f)
    }.build()

/**
 * The stepped connect shape's outer edge as a hairline: the shape's outline
 * in [color], [width] viewport units wide (256 units span the shape), drawn
 * just inside the edge so the shape's box, which clips, leaves all of it. The
 * light theme draws it in the drawer's hairline, ink at 16%, which reads as a
 * light grey on the page (owner, 2026-12-07); the dark theme draws none.
 */
fun connectShapeOutline(color: Color, width: Float): ImageVector {
    val scale = (256f - width) / 256f
    return ImageVector.Builder(
        name = "ConnectShapeOutline",
        defaultWidth = 256.dp,
        defaultHeight = 256.dp,
        viewportWidth = 256f,
        viewportHeight = 256f,
    ).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = scale, scaleY = scale)
        addPath(pathData = addPathNodes(GLOBE_SHAPE), stroke = SolidColor(color), strokeLineWidth = width / scale)
        clearGroup()
    }.build()
}

