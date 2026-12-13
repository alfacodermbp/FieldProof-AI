package com.fieldproof.ai.data.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.fieldproof.ai.data.perf.PerformanceMonitor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Lifecycle-aware CameraX session manager supporting:
 * - Live preview
 * - Throttled backpressure-safe ImageAnalysis
 * - High-resolution bounded still capture
 * - Flashlight/torch toggle
 * - Tap-to-focus metering
 * - Image rotation correction
 * - Clean resource release on lifecycle stop/exit
 */
class CameraSessionManager(
    private val context: Context,
    private val performanceMonitor: PerformanceMonitor
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val isProcessingFrame = AtomicBoolean(false)
    private val analysisPaused = AtomicBoolean(false)
    private val lastAnalyzedMs = AtomicLong(0L)

    fun setAnalysisPaused(paused: Boolean) {
        analysisPaused.set(paused)
    }

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onFrameAnalyzed: (Bitmap) -> Unit,
        onCameraError: (Throwable) -> Unit
    ) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                imageCapture = capture

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { useCase ->
                        useCase.setAnalyzer(analysisExecutor) { imageProxy ->
                            handleAnalysisFrame(imageProxy, onFrameAnalyzed)
                        }
                    }
                imageAnalysis = analysis

                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture,
                    analysis
                )
            } catch (t: Throwable) {
                onCameraError(t)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun handleAnalysisFrame(imageProxy: ImageProxy, onFrameAnalyzed: (Bitmap) -> Unit) {
        val startMs = System.currentTimeMillis()
        try {
            if (analysisPaused.get()) {
                return
            }
            val now = startMs
            val minInterval = performanceMonitor.recommendedFrameIntervalMs()
            if (now - lastAnalyzedMs.get() < minInterval) {
                return
            }
            if (!isProcessingFrame.compareAndSet(false, true)) {
                return
            }
            lastAnalyzedMs.set(now)
            val bitmap = imageProxyToBoundedBitmap(imageProxy, maxDimension = 960, cropToScanRegion = true)
            if (bitmap != null) {
                try {
                    onFrameAnalyzed(bitmap)
                } finally {
                    performanceMonitor.recordCameraFrameLatency(System.currentTimeMillis() - startMs)
                }
            }
        } catch (_: Throwable) {
            // Do not crash analyzer thread on malformed frame
        } finally {
            isProcessingFrame.set(false)
            imageProxy.close()
        }
    }

    suspend fun captureStillBitmap(): Bitmap = suspendCancellableCoroutine { cont ->
        val capture = imageCapture
        if (capture == null) {
            cont.resumeWithException(IllegalStateException("Camera capture is not ready yet."))
            return@suspendCancellableCoroutine
        }
        capture.takePicture(
            analysisExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bmp = imageProxyToBoundedBitmap(image, maxDimension = 1280, cropToScanRegion = true)
                            ?: throw IllegalStateException("Failed to decode captured still image.")
                        if (cont.isActive) cont.resume(bmp)
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.resumeWithException(t)
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    if (cont.isActive) cont.resumeWithException(exception)
                }
            }
        )
    }

    fun setTorchEnabled(enabled: Boolean): Boolean {
        val cam = camera ?: return false
        if (!cam.cameraInfo.hasFlashUnit()) return false
        cam.cameraControl.enableTorch(enabled)
        return true
    }

    fun triggerFocus(previewView: PreviewView, x: Float, y: Float) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    fun unbind() {
        runCatching { camera?.cameraControl?.enableTorch(false) }
        runCatching { imageAnalysis?.clearAnalyzer() }
        runCatching { cameraProvider?.unbindAll() }
        camera = null
        imageCapture = null
        imageAnalysis = null
    }

    fun release() {
        unbind()
        analysisExecutor.shutdownNow()
    }

    companion object {
        fun imageProxyToBoundedBitmap(
            image: ImageProxy,
            maxDimension: Int,
            cropToScanRegion: Boolean = false
        ): Bitmap? {
            val rawBitmap = if (image.format == ImageFormat.JPEG) {
                val buffer = image.planes[0].buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else if (image.format == ImageFormat.YUV_420_888) {
                yuv420ToBitmap(image)
            } else {
                null
            } ?: return null

            val rotated = rotateBitmapIfNeeded(rawBitmap, image.imageInfo.rotationDegrees)
            if (rotated !== rawBitmap) rawBitmap.recycle()

            val focused = if (cropToScanRegion) {
                cropCenterScanRegion(rotated, widthFraction = 0.78f, heightFraction = 0.54f).also {
                    if (it !== rotated) rotated.recycle()
                }
            } else {
                rotated
            }

            val scaled = downscaleIfNeeded(focused, maxDimension)
            if (scaled !== focused) focused.recycle()
            return scaled
        }

        fun cropCenterScanRegion(
            bitmap: Bitmap,
            widthFraction: Float = 0.78f,
            heightFraction: Float = 0.54f
        ): Bitmap {
            val cropW = (bitmap.width * widthFraction).toInt().coerceIn(64, bitmap.width)
            val cropH = (bitmap.height * heightFraction).toInt().coerceIn(64, bitmap.height)
            if (cropW >= bitmap.width && cropH >= bitmap.height) return bitmap
            val left = ((bitmap.width - cropW) / 2).coerceAtLeast(0)
            val top = ((bitmap.height - cropH) / 2).coerceAtLeast(0)
            return Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
        }

        private fun yuv420ToBitmap(image: ImageProxy): Bitmap? {
            val width = image.width
            val height = image.height
            val yPlane = image.planes[0]
            val uPlane = image.planes[1]
            val vPlane = image.planes[2]

            val yBuffer = yPlane.buffer
            val uBuffer = uPlane.buffer
            val vBuffer = vPlane.buffer

            val nv21 = ByteArray(width * height * 3 / 2)
            val yRowStride = yPlane.rowStride
            val yPixelStride = yPlane.pixelStride
            var pos = 0
            if (yPixelStride == 1 && yRowStride == width) {
                yBuffer.rewind()
                yBuffer.get(nv21, 0, width * height)
                pos = width * height
            } else {
                val rowBuf = ByteArray(yRowStride)
                for (row in 0 until height) {
                    yBuffer.position(row * yRowStride)
                    val len = minOf(yBuffer.remaining(), yRowStride)
                    yBuffer.get(rowBuf, 0, len)
                    for (col in 0 until width) {
                        nv21[pos++] = rowBuf[col * yPixelStride]
                    }
                }
            }

            val chromaHeight = height / 2
            val chromaWidth = width / 2
            val uRowStride = uPlane.rowStride
            val vRowStride = vPlane.rowStride
            val uPixelStride = uPlane.pixelStride
            val vPixelStride = vPlane.pixelStride

            for (row in 0 until chromaHeight) {
                for (col in 0 until chromaWidth) {
                    val vIndex = row * vRowStride + col * vPixelStride
                    val uIndex = row * uRowStride + col * uPixelStride
                    nv21[pos++] = if (vIndex < vBuffer.limit()) vBuffer.get(vIndex) else 128.toByte()
                    nv21[pos++] = if (uIndex < uBuffer.limit()) uBuffer.get(uIndex) else 128.toByte()
                }
            }

            val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
            val out = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, width, height), 85, out)
            val jpegBytes = out.toByteArray()
            return BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
        }

        private fun rotateBitmapIfNeeded(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
            if (rotationDegrees == 0) return bitmap
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }

        fun downscaleIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
            val maxSide = maxOf(bitmap.width, bitmap.height)
            if (maxSide <= maxDimension) return bitmap
            val scale = maxDimension.toFloat() / maxSide.toFloat()
            val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bitmap, w, h, true)
        }
    }
}
