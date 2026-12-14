package com.royalassistant.app.service

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import com.royalassistant.core.vision.RgbaFrame
import com.royalassistant.core.vision.ScreenCapturer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Official MediaProjection-based [ScreenCapturer] converting virtual display frames into [RgbaFrame].
 */
class ScreenCaptureManager(context: Context) : ScreenCapturer {
    private val appContext = context.applicationContext
    private val projectionManager =
        appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null

    private var screenWidth = 0
    private var screenHeight = 0

    val isReady: Boolean
        get() = mediaProjection != null && imageReader != null

    fun start(resultCode: Int, data: Intent, width: Int, height: Int, densityDpi: Int) {
        stop()
        screenWidth = width
        screenHeight = height

        val thread = HandlerThread("ScreenCaptureThread").apply { start() }
        captureThread = thread
        val handler = Handler(thread.looper)

        val projection = projectionManager.getMediaProjection(resultCode, data)
        mediaProjection = projection

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stop()
            }
        }, handler)

        virtualDisplay = projection?.createVirtualDisplay(
            "RoyalAssistantDisplay",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )
    }

    override suspend fun capture(): RgbaFrame? = withContext(Dispatchers.Default) {
        val reader = imageReader ?: return@withContext null
        val image = reader.acquireLatestImage() ?: return@withContext null
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride

            val rawBytes = ByteArray(buffer.remaining())
            buffer.get(rawBytes)

            val pixels = IntArray(screenWidth * screenHeight)
            for (y in 0 until screenHeight) {
                val srcRowOffset = y * rowStride
                val dstRowOffset = y * screenWidth
                for (x in 0 until screenWidth) {
                    val idx = srcRowOffset + x * pixelStride
                    val r = rawBytes[idx].toInt() and 0xFF
                    val g = rawBytes[idx + 1].toInt() and 0xFF
                    val b = rawBytes[idx + 2].toInt() and 0xFF
                    val a = rawBytes[idx + 3].toInt() and 0xFF
                    pixels[dstRowOffset + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            RgbaFrame(screenWidth, screenHeight, pixels)
        } finally {
            image.close()
        }
    }

    fun stop() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.stop()
        mediaProjection = null
        captureThread?.quitSafely()
        captureThread = null
    }
}
