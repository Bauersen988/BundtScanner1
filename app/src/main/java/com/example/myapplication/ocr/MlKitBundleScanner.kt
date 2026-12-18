package com.example.myapplication.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.ScannedBundle
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class MlKitBundleScanner(private val context: Context) {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun scanBundleImage(
        imageUri: Uri,
        columns: List<DeliveryColumn>,
        metadataOverride: ScanMetadataOverride? = null
    ): ScannedBundle = withContext(Dispatchers.IO) {
        val inputImage = InputImage.fromFilePath(context, imageUri)
        val visionText = recognizer.process(inputImage).await()
        val uprightWidth = if (inputImage.rotationDegrees == 90 || inputImage.rotationDegrees == 270) {
            inputImage.height.toFloat()
        } else {
            inputImage.width.toFloat()
        }
        val uprightHeight = if (inputImage.rotationDegrees == 90 || inputImage.rotationDegrees == 270) {
            inputImage.width.toFloat()
        } else {
            inputImage.height.toFloat()
        }

        val ocrDocument = toOcrDocument(
            visionText = visionText,
            imageWidth = uprightWidth,
            imageHeight = uprightHeight
        )

        BundleLabelParser.parse(
            document = ocrDocument,
            existingColumns = columns,
            metadataOverride = metadataOverride
        )
    }

    /**
     * Rotates the captured camera Bitmap upright, crops it strictly to the visual
     * rectangular overlay frame, and runs on-device ML Kit OCR only on that cropped region.
     */
    suspend fun scanCroppedBitmap(
        rawBitmap: Bitmap,
        rotationDegrees: Int,
        previewWidth: Int,
        previewHeight: Int,
        overlayRect: NormalizedCropRect,
        columns: List<DeliveryColumn>,
        metadataOverride: ScanMetadataOverride
    ): ScannedBundle = withContext(Dispatchers.IO) {
        val uprightBitmap = rotateBitmapUpright(rawBitmap, rotationDegrees)
        var croppedBitmap: Bitmap? = null
        try {
            val crop = CameraCropMapper.mapOverlayToBitmapRect(
                bitmapWidth = uprightBitmap.width,
                bitmapHeight = uprightBitmap.height,
                previewWidth = previewWidth,
                previewHeight = previewHeight,
                overlay = overlayRect
            )
            croppedBitmap = Bitmap.createBitmap(
                uprightBitmap,
                crop.left,
                crop.top,
                crop.width,
                crop.height
            )

            val inputImage = InputImage.fromBitmap(croppedBitmap, 0)
            val visionText = recognizer.process(inputImage).await()
            val ocrDocument = toOcrDocument(
                visionText = visionText,
                imageWidth = croppedBitmap.width.toFloat(),
                imageHeight = croppedBitmap.height.toFloat()
            )

            BundleLabelParser.parse(
                document = ocrDocument,
                existingColumns = columns,
                metadataOverride = metadataOverride.copy(isCroppedAddressBlock = true)
            )
        } finally {
            croppedBitmap?.recycle()
            if (uprightBitmap !== rawBitmap) {
                uprightBitmap.recycle()
            }
        }
    }

    private fun rotateBitmapUpright(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        val normalized = ((rotationDegrees % 360) + 360) % 360
        if (normalized == 0) return bitmap
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun toOcrDocument(
        visionText: Text,
        imageWidth: Float,
        imageHeight: Float
    ): OcrDocument {
        val lines = mutableListOf<OcrLine>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val rect = line.boundingBox ?: continue
                val words = line.elements.mapNotNull { element ->
                    val eRect = element.boundingBox ?: return@mapNotNull null
                    OcrWord(
                        text = element.text,
                        box = OcrBox(
                            left = eRect.left.toFloat(),
                            top = eRect.top.toFloat(),
                            right = eRect.right.toFloat(),
                            bottom = eRect.bottom.toFloat()
                        )
                    )
                }
                lines += OcrLine(
                    text = line.text,
                    box = OcrBox(
                        left = rect.left.toFloat(),
                        top = rect.top.toFloat(),
                        right = rect.right.toFloat(),
                        bottom = rect.bottom.toFloat()
                    ),
                    words = words
                )
            }
        }
        val docW = if (imageWidth > 0f) imageWidth else (lines.maxOfOrNull { it.box.right } ?: 1000f)
        val docH = if (imageHeight > 0f) imageHeight else (lines.maxOfOrNull { it.box.bottom } ?: 1400f)
        return OcrDocument(width = docW, height = docH, lines = lines)
    }
}
