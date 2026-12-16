package com.example.myapplication.ocr

import android.content.Context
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
        columns: List<DeliveryColumn>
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
            existingColumns = columns
        )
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
