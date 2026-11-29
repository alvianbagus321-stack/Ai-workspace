package com.example.device

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.core.model.ScreenshotArtifact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.resume

data class ScreenCaptureState(
    val sessionActive: Boolean = false,
    val lastArtifact: ScreenshotArtifact? = null,
    val statusMessage: String = "No active screen capture session. Requires explicit user consent per capture.",
    val lastError: String? = null
)

/**
 * Manages user-authorized Android MediaProjection single-frame screen captures.
 * Android 14+ compliant:
 * - Never caches or reuses a MediaProjection consent token across sessions.
 * - Starts NexaCaptureForegroundService before obtaining MediaProjection.
 * - Immediately releases VirtualDisplay, ImageReader, and MediaProjection after capture or on Stop.
 * - Stores transient screenshots inside app cache so the user can inspect or delete them anytime.
 */
object ScreenCaptureController {

    private val _state = MutableStateFlow(ScreenCaptureState())
    val state: StateFlow<ScreenCaptureState> = _state.asStateFlow()

    @Volatile
    private var activeProjection: MediaProjection? = null

    @Volatile
    private var activeDisplay: VirtualDisplay? = null

    @Volatile
    private var activeImageReader: ImageReader? = null

    fun createConsentIntent(context: Context): Intent {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return manager.createScreenCaptureIntent()
    }

    suspend fun captureSingleFrameFromConsent(
        context: Context,
        resultCode: Int,
        resultData: Intent?
    ): Result<ScreenshotArtifact> = withContext(Dispatchers.Main) {
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            _state.value = _state.value.copy(
                sessionActive = false,
                statusMessage = "Screen capture consent was declined by user.",
                lastError = "User declined MediaProjection consent"
            )
            return@withContext Result.failure(SecurityException("Screen capture consent denied by user."))
        }

        stopActiveCaptureSession(context)

        try {
            val foregroundReady = NexaCaptureForegroundService.prepareStartSignal()
            ContextCompat.startForegroundService(context, NexaCaptureForegroundService.createStartIntent(context))
            _state.value = _state.value.copy(
                sessionActive = true,
                statusMessage = "Screen capture active — preparing Android 14 foreground service...",
                lastError = null
            )
            withTimeoutOrNull(3_000L) { foregroundReady.await() }

            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, resultData)
                ?: return@withContext Result.failure(IllegalStateException("System returned null MediaProjection."))

            activeProjection = projection
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    cleanupResources(context)
                }
            }, Handler(Looper.getMainLooper()))

            val metrics = context.resources.displayMetrics
            val width = metrics.widthPixels.coerceIn(360, 1440)
            val height = metrics.heightPixels.coerceIn(640, 3200)
            val density = metrics.densityDpi

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            activeImageReader = reader

            val display = projection.createVirtualDisplay(
                "NexaSingleFrameCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                Handler(Looper.getMainLooper())
            )
            activeDisplay = display

            val bitmap = withTimeoutOrNull(4_500L) {
                suspendCancellableCoroutine<Bitmap?> { cont ->
                    reader.setOnImageAvailableListener({ r ->
                        val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                        try {
                            val plane = image.planes[0]
                            val buffer = plane.buffer
                            val pixelStride = plane.pixelStride
                            val rowStride = plane.rowStride
                            val rowPadding = rowStride - pixelStride * width
                            val rawBitmap = Bitmap.createBitmap(
                                width + rowPadding / pixelStride,
                                height,
                                Bitmap.Config.ARGB_8888
                            )
                            rawBitmap.copyPixelsFromBuffer(buffer)
                            val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, width, height)
                            if (cropped != rawBitmap) rawBitmap.recycle()
                            r.setOnImageAvailableListener(null, null)
                            if (cont.isActive) cont.resume(cropped)
                        } catch (_: Exception) {
                            if (cont.isActive) cont.resume(null)
                        } finally {
                            image.close()
                        }
                    }, Handler(Looper.getMainLooper()))
                }
            }

            // Always tear down single-use MediaProjection right after capture
            cleanupResources(context)

            if (bitmap == null) {
                val err = "No frame received (screen may be protected by FLAG_SECURE or capture timed out)."
                _state.value = _state.value.copy(
                    sessionActive = false,
                    statusMessage = err,
                    lastError = err
                )
                return@withContext Result.failure(IllegalStateException(err))
            }

            val artifact = withContext(Dispatchers.IO) {
                val cacheDir = File(context.cacheDir, "nexa_captures").apply { mkdirs() }
                val id = "cap_${UUID.randomUUID().toString().take(8)}"
                val file = File(cacheDir, "$id.png")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 92, out)
                }
                val result = ScreenshotArtifact(
                    artifactId = id,
                    filePath = file.canonicalPath,
                    widthPx = bitmap.width,
                    heightPx = bitmap.height,
                    capturedAt = System.currentTimeMillis(),
                    captureMethod = "MediaProjection (Single-Use Session)",
                    isProtectedOrPartial = false
                )
                bitmap.recycle()
                result
            }

            _state.value = ScreenCaptureState(
                sessionActive = false,
                lastArtifact = artifact,
                statusMessage = "Static screenshot captured (${artifact.widthPx}x${artifact.heightPx}). Session ended cleanly.",
                lastError = null
            )
            Result.success(artifact)
        } catch (e: Exception) {
            cleanupResources(context)
            val err = "Screen capture failed: ${e.message}"
            _state.value = _state.value.copy(
                sessionActive = false,
                statusMessage = err,
                lastError = err
            )
            Result.failure(e)
        }
    }

    fun stopActiveCaptureSession(context: Context) {
        cleanupResources(context)
        _state.value = _state.value.copy(
            sessionActive = false,
            statusMessage = "Screen capture stopped."
        )
    }

    fun deleteLastScreenshotArtifact() {
        val path = _state.value.lastArtifact?.filePath
        if (!path.isNullOrBlank()) {
            runCatching { File(path).delete() }
        }
        _state.value = _state.value.copy(
            lastArtifact = null,
            statusMessage = "Screenshot artifact deleted from temporary cache."
        )
    }

    private fun cleanupResources(context: Context) {
        runCatching { activeImageReader?.setOnImageAvailableListener(null, null) }
        runCatching { activeDisplay?.release() }
        runCatching { activeImageReader?.close() }
        runCatching { activeProjection?.stop() }
        activeDisplay = null
        activeImageReader = null
        activeProjection = null
        runCatching { context.stopService(Intent(context, NexaCaptureForegroundService::class.java)) }
    }
}
