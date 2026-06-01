package com.example.eulerangles.camera

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.CameraInfoUnavailableException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraProvider(private val context: Context) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null

    fun bindToLifecycle(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onFrame: (ImageProxy, PreviewView, Boolean) -> Unit
    ) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            cameraProvider = cameraProviderFuture.get()
            val provider = cameraProvider ?: return@addListener

            val hasFront = try {
                provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
            } catch (_: CameraInfoUnavailableException) {
                false
            }
            val hasBack = try {
                provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
            } catch (_: CameraInfoUnavailableException) {
                false
            }

            val selectorAndIsFront = when {
                hasFront -> Pair(CameraSelector.DEFAULT_FRONT_CAMERA, true)
                hasBack -> Pair(CameraSelector.DEFAULT_BACK_CAMERA, false)
                else -> Pair(CameraSelector.DEFAULT_FRONT_CAMERA, true)
            }

            val selector = selectorAndIsFront.first
            val isFront = selectorAndIsFront.second

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(executor) { imageProxy ->
                        onFrame(imageProxy, previewView, isFront)
                    }
                }

            provider.unbindAll()
            try {
                provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    analyzer
                )
            } catch (e: Exception) {
                Log.e("CameraProvider", "Primary bind failed: ${e.message}", e)
                val fallback = if (selector == CameraSelector.DEFAULT_FRONT_CAMERA) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }

                try {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        fallback,
                        preview,
                        analyzer
                    )
                    Log.w("CameraProvider", "Fallback camera bind succeeded")
                } catch (fallbackError: Exception) {
                    Log.e("CameraProvider", "Fallback bind failed: ${fallbackError.message}", fallbackError)
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun shutdown() {
        executor.shutdown()
        cameraProvider?.unbindAll()
    }
}