package com.example.eulerangles.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import android.graphics.Matrix
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.example.eulerangles.math.GazeCalculator

class FaceProcessor(private val context: Context) {
    private var landmarker: FaceLandmarker? = null
    private var callback: ((FaceLandmarkerResult) -> Unit)? = null

    init {
        try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath("face_landmarker.task")
                .build()

            val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumFaces(1)
                .setOutputFaceBlendshapes(true)
                .setOutputFacialTransformationMatrixes(true)
                .setResultListener { result, _ ->
                    try {
                        // compute pupil positions mapped to preview view if sizes available
                        val faceLandmarksList = result.faceLandmarks()
                        if (faceLandmarksList.isNotEmpty()) {
                            val face = faceLandmarksList[0]
                            val landmarks: List<NormalizedLandmark> = face

                            // compute pupil positions in image normalized coords
                            val pupilPositions = GazeCalculator.pupilPositions(landmarks)

                            if (lastFrameWidth > 0 && lastFrameHeight > 0 && lastPreviewWidth > 0 && lastPreviewHeight > 0) {
                                val left = pupilPositions.first
                                val right = pupilPositions.second

                                val mappedLeft = mapImageToView(left[0], left[1])
                                val mappedRight = mapImageToView(right[0], right[1])

                                externalCallback?.invoke(result, Pair(mappedLeft, mappedRight))
                            } else {
                                externalCallback?.invoke(result, null)
                            }
                        } else {
                            externalCallback?.invoke(result, null)
                        }
                    } catch (e: Exception) {
                        Log.e("FaceProcessor", "result listener error: ${e.message}")
                        externalCallback?.invoke(result, null)
                    }
                }
                .setErrorListener { error ->
                    Log.e("FaceProcessor", "MediaPipe error: ${error.message}")
                }
                .build()

            landmarker = FaceLandmarker.createFromOptions(context, options)
        } catch (e: Exception) {
            Log.e("FaceProcessor", "Failed to create landmarker: ${e.message}", e)
        }
    }

    fun setOnResult(block: (FaceLandmarkerResult, Pair<FloatArray, FloatArray>?) -> Unit) {
        callback = { result ->
            // placeholder, real delivery happens in result listener where we have last frame/preview sizes
            block(result, null)
        }
        externalCallback = block
    }

    private var externalCallback: ((FaceLandmarkerResult, Pair<FloatArray, FloatArray>?) -> Unit)? = null

    @OptIn(ExperimentalGetImage::class)
    fun analyze(imageProxy: ImageProxy, previewView: androidx.camera.view.PreviewView, isFront: Boolean) {
        val image = imageProxy.image
        if (image != null) {
            try {
                val bitmap = when (image.format) {
                    ImageFormat.YUV_420_888 -> yuvToRgb(image)
                    else -> null
                }

                bitmap?.let {
                    val rotationDegrees = imageProxy.imageInfo.rotationDegrees
                    val rotatedBitmap = rotateBitmap(it, rotationDegrees)

                    // store last frame and preview sizes for mapping later
                    lastFrameWidth = rotatedBitmap.width
                    lastFrameHeight = rotatedBitmap.height
                    lastPreviewWidth = previewView.width
                    lastPreviewHeight = previewView.height
                    lastIsFront = isFront

                    val mpImage = BitmapImageBuilder(rotatedBitmap).build()
                    val ts = SystemClock.uptimeMillis()
                    if (landmarker == null) {
                        Log.e("FaceProcessor", "Landmarker is null, frame skipped")
                    } else {
                        landmarker?.detectAsync(mpImage, ts)
                    }
                }
            } catch (e: Exception) {
                Log.e("FaceProcessor", "analyze error: ${e.message}", e)
            } finally {
                imageProxy.close()
            }
        } else {
            imageProxy.close()
        }
    }

    private var lastFrameWidth: Int = 0
    private var lastFrameHeight: Int = 0
    private var lastPreviewWidth: Int = 0
    private var lastPreviewHeight: Int = 0
    private var lastIsFront: Boolean = true

    private fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees % 360 == 0) return source

        val matrix = Matrix().apply {
            postRotate(rotationDegrees.toFloat())
        }

        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun mapImageToView(normX: Float, normY: Float): FloatArray {
        // normX/Y are relative to image (0..1). Convert to image pixels
        val imgX = normX * lastFrameWidth
        val imgY = normY * lastFrameHeight

        // scale to fill center (center crop)
        val scale = maxOf(lastPreviewWidth.toFloat() / lastFrameWidth.toFloat(), lastPreviewHeight.toFloat() / lastFrameHeight.toFloat())
        val scaledW = lastFrameWidth * scale
        val scaledH = lastFrameHeight * scale

        val offsetX = (lastPreviewWidth - scaledW) / 2f
        val offsetY = (lastPreviewHeight - scaledH) / 2f

        val viewX = imgX * scale + offsetX
        val viewY = imgY * scale + offsetY

        var nx = (viewX / lastPreviewWidth).coerceIn(0f, 1f)
        val ny = (viewY / lastPreviewHeight).coerceIn(0f, 1f)

        // If preview is mirrored (front camera), flip X to match UI
        if (lastIsFront) nx = 1f - nx

        return floatArrayOf(nx, ny)
    }

    /**
     * Преобразует YUV420 в RGB Bitmap (упрощенная версия)
     */
    private fun yuvToRgb(image: Image): Bitmap? {
        return try {
            val planes = image.planes
            val width = image.width
            val height = image.height

            val yBuffer = planes[0].buffer
            val uBuffer = planes[1].buffer
            val vBuffer = planes[2].buffer

            val yRowStride = planes[0].rowStride
            val yPixelStride = planes[0].pixelStride
            val uRowStride = planes[1].rowStride
            val uPixelStride = planes[1].pixelStride
            val vRowStride = planes[2].rowStride
            val vPixelStride = planes[2].pixelStride

            val yData = ByteArray(yBuffer.remaining()).also { yBuffer.get(it) }
            val uData = ByteArray(uBuffer.remaining()).also { uBuffer.get(it) }
            val vData = ByteArray(vBuffer.remaining()).also { vBuffer.get(it) }

            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val uvY = y / 2
                for (x in 0 until width) {
                    val uvX = x / 2

                    val yIndex = y * yRowStride + x * yPixelStride
                    val uIndex = uvY * uRowStride + uvX * uPixelStride
                    val vIndex = uvY * vRowStride + uvX * vPixelStride

                    val yValue = (yData.getOrNull(yIndex)?.toInt() ?: 0) and 0xFF
                    val uValue = ((uData.getOrNull(uIndex)?.toInt() ?: 128) and 0xFF) - 128
                    val vValue = ((vData.getOrNull(vIndex)?.toInt() ?: 128) and 0xFF) - 128

                    val yFloat = (yValue - 16).coerceAtLeast(0)
                    val r = (1.164f * yFloat + 1.596f * vValue).toInt().coerceIn(0, 255)
                    val g = (1.164f * yFloat - 0.392f * uValue - 0.813f * vValue).toInt().coerceIn(0, 255)
                    val b = (1.164f * yFloat + 2.017f * uValue).toInt().coerceIn(0, 255)

                    pixels[y * width + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            bitmap
        } catch (e: Exception) {
            Log.e("FaceProcessor", "yuvToRgb error: ${e.message}", e)
            null
        }
    }

    fun close() {
        landmarker?.close()
    }
}