package com.koaladevelopments.stickerstudio.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.koaladevelopments.kodevui.KODevTheme
import kotlin.math.max
import kotlin.math.min

/** Crop state in pixels of a viewport [side] px wide: zoom 1 to 5, offset from center. */
data class CropState(val scale: Float = 1f, val offset: Offset = Offset.Zero, val side: Float = 1f)

/** Square crop: pinch to zoom, drag to frame. The image always covers the square. */
@Composable
fun CropStep(bitmap: Bitmap, state: CropState, onChange: (CropState) -> Unit) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clipToBounds()
            .border(2.dp, KODevTheme.colors.borderStrong)
            .semantics { contentDescription = "Recorte da imagem. Use dois dedos para ampliar e arraste para enquadrar." },
        contentAlignment = Alignment.Center,
    ) {
        val side = constraints.maxWidth.toFloat()
        val base = side / min(bitmap.width, bitmap.height)
        val density = LocalDensity.current
        val shownW = bitmap.width * base
        val shownH = bitmap.height * base
        Image(
            image,
            contentDescription = null,
            modifier = Modifier
                .requiredSize(with(density) { shownW.toDp() }, with(density) { shownH.toDp() })
                .graphicsLayer {
                    scaleX = state.scale
                    scaleY = state.scale
                    translationX = state.offset.x
                    translationY = state.offset.y
                },
        )
        // Gestures on an unscaled layer over the image, so pan is in viewport pixels.
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(bitmap, side) {
                    var current = state.copy(side = side)
                    onChange(current)
                    detectTransformGestures { _, pan, zoom, _ ->
                        val scale = (current.scale * zoom).coerceIn(1f, 5f)
                        current = CropState(scale, clamp(current.offset + pan, shownW * scale, shownH * scale, side), side)
                        onChange(current)
                    }
                },
        )
    }
}

private fun clamp(offset: Offset, width: Float, height: Float, side: Float): Offset {
    val maxX = max(0f, (width - side) / 2)
    val maxY = max(0f, (height - side) / 2)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

/** The square the user framed, cut out of [bitmap]. */
fun crop(bitmap: Bitmap, state: CropState): Bitmap {
    val base = state.side / min(bitmap.width, bitmap.height) * state.scale
    val left = state.side / 2 + state.offset.x - bitmap.width * base / 2
    val top = state.side / 2 + state.offset.y - bitmap.height * base / 2
    val size = (state.side / base).toInt().coerceAtMost(minOf(bitmap.width, bitmap.height))
    val x = (-left / base).toInt().coerceIn(0, bitmap.width - size)
    val y = (-top / base).toInt().coerceIn(0, bitmap.height - size)
    return Bitmap.createBitmap(bitmap, x, y, size, size)
}

/** The square the user framed, as fractions of [bitmap]'s size, as the animated encoder expects it. */
fun normalizedCrop(bitmap: Bitmap, state: CropState): android.graphics.RectF {
    val base = state.side / min(bitmap.width, bitmap.height) * state.scale
    val left = -(state.side / 2 + state.offset.x - bitmap.width * base / 2) / base
    val top = -(state.side / 2 + state.offset.y - bitmap.height * base / 2) / base
    val size = state.side / base
    return android.graphics.RectF(left / bitmap.width, top / bitmap.height, (left + size) / bitmap.width, (top + size) / bitmap.height)
}
