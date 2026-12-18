package com.example.myapplication.ocr

import kotlin.math.roundToInt

/**
 * Normalized (0f..1f) rectangle representing the visual crop overlay frame
 * relative to the camera preview container.
 */
data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    init {
        require(left in 0f..1f && right in 0f..1f && left < right) {
            "Invalid horizontal crop bounds: $left..$right"
        }
        require(top in 0f..1f && bottom in 0f..1f && top < bottom) {
            "Invalid vertical crop bounds: $top..$bottom"
        }
    }

    companion object {
        /**
         * Focused rectangular frame sized to capture an address column / address block
         * cleanly while excluding label headers, barcodes, and UI bars.
         */
        val DEFAULT_ADDRESS_FRAME = NormalizedCropRect(
            left = 0.06f,
            top = 0.16f,
            right = 0.94f,
            bottom = 0.74f
        )
    }
}

data class PixelCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

/**
 * Maps a normalized overlay rectangle drawn over a FILL_CENTER PreviewView onto
 * exact pixel coordinates of the upright captured Bitmap, avoiding aspect-ratio
 * distortion between camera sensor frames (e.g. 4:3) and tall phone screens (e.g. 20:9).
 */
object CameraCropMapper {

    fun mapOverlayToBitmapRect(
        bitmapWidth: Int,
        bitmapHeight: Int,
        previewWidth: Int,
        previewHeight: Int,
        overlay: NormalizedCropRect
    ): PixelCropRect {
        val safeBmpW = bitmapWidth.coerceAtLeast(1)
        val safeBmpH = bitmapHeight.coerceAtLeast(1)

        if (previewWidth <= 0 || previewHeight <= 0) {
            val left = (overlay.left * safeBmpW).roundToInt().coerceIn(0, safeBmpW - 1)
            val top = (overlay.top * safeBmpH).roundToInt().coerceIn(0, safeBmpH - 1)
            val right = (overlay.right * safeBmpW).roundToInt().coerceIn(left + 1, safeBmpW)
            val bottom = (overlay.bottom * safeBmpH).roundToInt().coerceIn(top + 1, safeBmpH)
            return PixelCropRect(left, top, right - left, bottom - top)
        }

        val bmpAspect = safeBmpW.toFloat() / safeBmpH.toFloat()
        val viewAspect = previewWidth.toFloat() / previewHeight.toFloat()

        // Under PreviewView.ScaleType.FILL_CENTER, the image uniformly fills the view
        // and the excess along the longer relative axis is center-cropped out.
        val visibleWidth: Float
        val visibleHeight: Float
        val offsetX: Float
        val offsetY: Float

        if (bmpAspect > viewAspect) {
            visibleHeight = safeBmpH.toFloat()
            visibleWidth = safeBmpH.toFloat() * viewAspect
            offsetX = (safeBmpW.toFloat() - visibleWidth) / 2f
            offsetY = 0f
        } else {
            visibleWidth = safeBmpW.toFloat()
            visibleHeight = safeBmpW.toFloat() / viewAspect
            offsetX = 0f
            offsetY = (safeBmpH.toFloat() - visibleHeight) / 2f
        }

        val left = (offsetX + overlay.left * visibleWidth).roundToInt().coerceIn(0, safeBmpW - 1)
        val top = (offsetY + overlay.top * visibleHeight).roundToInt().coerceIn(0, safeBmpH - 1)
        val right = (offsetX + overlay.right * visibleWidth).roundToInt().coerceIn(left + 1, safeBmpW)
        val bottom = (offsetY + overlay.bottom * visibleHeight).roundToInt().coerceIn(top + 1, safeBmpH)

        return PixelCropRect(
            left = left,
            top = top,
            width = right - left,
            height = bottom - top
        )
    }
}
