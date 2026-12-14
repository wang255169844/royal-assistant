package com.royalassistant.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.royalassistant.core.config.OcrRegionSpec
import com.royalassistant.core.vision.CoordinateScaler
import com.royalassistant.core.vision.OcrBlock
import com.royalassistant.core.vision.OcrRecognizer
import com.royalassistant.core.vision.OcrResult
import com.royalassistant.core.vision.RectPx
import com.royalassistant.core.vision.RgbaFrame
import com.royalassistant.core.vision.TemplateProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Loads template images into [RgbaFrame] with in-memory caching.
 * Checks `filesDir/<assetPath>` first so users can hot-swap PNG templates without recompiling.
 */
class AssetTemplateProvider(private val context: Context) : TemplateProvider {
    private val cache = ConcurrentHashMap<String, RgbaFrame>()

    override suspend fun loadTemplate(assetPath: String): RgbaFrame? = withContext(Dispatchers.IO) {
        cache[assetPath]?.let { return@withContext it }

        val bitmap = runCatching {
            val overrideFile = File(context.filesDir, assetPath)
            if (overrideFile.exists()) {
                BitmapFactory.decodeFile(overrideFile.absolutePath)
            } else {
                context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
            }
        }.getOrNull() ?: return@withContext null

        val argb = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(argb.width * argb.height)
        argb.getPixels(pixels, 0, argb.width, 0, 0, argb.width, argb.height)
        val frame = RgbaFrame(argb.width, argb.height, pixels)
        if (argb !== bitmap) argb.recycle()
        bitmap.recycle()
        cache[assetPath] = frame
        frame
    }
}

/**
 * Local offline OCR bridge powered by Google ML Kit (Chinese + Latin).
 * Swap this implementation if you prefer PaddleOCR / Tesseract JNI.
 */
class MlKitOcrRecognizer : OcrRecognizer {
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    override suspend fun recognize(frame: RgbaFrame, spec: OcrRegionSpec): OcrResult {
        val rect = CoordinateScaler.toPixelRect(spec.region, frame.width, frame.height)
        val cropBitmap = Bitmap.createBitmap(rect.width, rect.height, Bitmap.Config.ARGB_8888)
        cropBitmap.setPixels(
            frame.pixels,
            rect.top * frame.width + rect.left,
            frame.width,
            0,
            0,
            rect.width,
            rect.height
        )

        return try {
            val image = InputImage.fromBitmap(cropBitmap, 0)
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        val blocks = result.textBlocks.map { block ->
                            val box = block.boundingBox
                            OcrBlock(
                                text = block.text,
                                bounds = box?.let {
                                    RectPx(
                                        rect.left + it.left,
                                        rect.top + it.top,
                                        rect.left + it.right,
                                        rect.top + it.bottom
                                    )
                                }
                            )
                        }
                        if (cont.isActive) {
                            cont.resume(OcrResult(fullText = result.text, blocks = blocks))
                        }
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(OcrResult(fullText = ""))
                    }
            }
        } finally {
            cropBitmap.recycle()
        }
    }
}
