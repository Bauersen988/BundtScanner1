package com.example.myapplication

import com.example.myapplication.ocr.CameraCropMapper
import com.example.myapplication.ocr.NormalizedCropRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraCropMapperTest {

    @Test
    fun mapsFillCenterOverlayCorrectlyFor4By3PhotoOnTallPhoneScreen() {
        // Upright 3:4 portrait photo (3000x4000, aspect 0.75) shown in 1080x2400 FILL_CENTER preview (aspect 0.45)
        // Visible width inside bitmap = 4000 * 0.45 = 1800, offsetX = (3000 - 1800) / 2 = 600
        val overlay = NormalizedCropRect(left = 0.10f, top = 0.20f, right = 0.90f, bottom = 0.80f)
        val rect = CameraCropMapper.mapOverlayToBitmapRect(
            bitmapWidth = 3000,
            bitmapHeight = 4000,
            previewWidth = 1080,
            previewHeight = 2400,
            overlay = overlay
        )

        assertEquals(780, rect.left)   // 600 + 0.10 * 1800
        assertEquals(800, rect.top)    // 0 + 0.20 * 4000
        assertEquals(1440, rect.width) // 0.80 * 1800
        assertEquals(2400, rect.height) // 0.60 * 4000
    }

    @Test
    fun mapsFillCenterOverlayCorrectlyWhenBitmapIsTallerThanPreview() {
        // Bitmap 1000x2000 (aspect 0.50) in 1000x1000 square preview (aspect 1.0)
        // Visible height = 1000 / 1.0 = 1000, offsetY = (2000 - 1000) / 2 = 500
        val overlay = NormalizedCropRect(left = 0.10f, top = 0.20f, right = 0.90f, bottom = 0.80f)
        val rect = CameraCropMapper.mapOverlayToBitmapRect(
            bitmapWidth = 1000,
            bitmapHeight = 2000,
            previewWidth = 1000,
            previewHeight = 1000,
            overlay = overlay
        )

        assertEquals(100, rect.left)
        assertEquals(700, rect.top)    // 500 + 0.20 * 1000
        assertEquals(800, rect.width)
        assertEquals(600, rect.height) // 0.60 * 1000
        assertTrue(rect.left + rect.width <= 1000)
        assertTrue(rect.top + rect.height <= 2000)
    }
}
