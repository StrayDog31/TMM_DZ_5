package com.example.eulerangles

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import com.example.eulerangles.camera.CameraProvider
import com.example.eulerangles.math.EulerConverter
import com.example.eulerangles.math.GazeCalculator
import com.example.eulerangles.ml.FaceProcessor
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TrackerState(
    val pitch: Float = 0f,
    val yaw: Float = 0f,
    val roll: Float = 0f,
    val leftPupilX: Float = 0.5f,
    val leftPupilY: Float = 0.5f,
    val rightPupilX: Float = 0.5f,
    val rightPupilY: Float = 0.5f,
    val leftEyeOriginX: Float = 0f,
    val leftEyeOriginY: Float = 0f,
    val leftEyeOriginZ: Float = 0.4f,
    val rightEyeOriginX: Float = 0f,
    val rightEyeOriginY: Float = 0f,
    val rightEyeOriginZ: Float = 0.4f,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val gazeZ: Float = 1f,
    val gazeTargetX: Float = 0.5f,
    val gazeTargetY: Float = 0.5f,
    val faceDetected: Boolean = false,
    val glassesProb: Float = 0f
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(TrackerState())
    val state: StateFlow<TrackerState> = _state.asStateFlow()

    private var camera: CameraProvider? = null
    private var faceProcessor: FaceProcessor? = null

    fun init(context: Context, lifecycleOwner: LifecycleOwner) {
        camera = CameraProvider(context)
        faceProcessor = FaceProcessor(context)

        faceProcessor?.setOnResult { result, mapped ->
            processFaceResult(result, mapped)
        }
    }

    private fun processFaceResult(result: FaceLandmarkerResult, mapped: Pair<FloatArray, FloatArray>?) {
        try {
            // Получаем список лиц
            val faceLandmarksList = result.faceLandmarks()
            if (faceLandmarksList.isEmpty()) {
                _state.value = TrackerState(faceDetected = false)
                return
            }

            val face = faceLandmarksList[0]

            // FaceLandmarkerResult.faceLandmarks() уже возвращает List<List<NormalizedLandmark>>
            val landmarks: List<NormalizedLandmark> = face

            if (landmarks.isEmpty()) {
                _state.value = TrackerState(faceDetected = false)
                return
            }

            // Получаем матрицу поворота
            val matricesList = result.facialTransformationMatrixes()
            val rotationMatrix = if (matricesList.isPresent && matricesList.get().isNotEmpty()) {
                val matrix = matricesList.get()[0]
                try {
                    val floatArray = FloatArray(16)
                    for (i in 0 until 16) {
                        floatArray[i] = matrix.getOrNull(i) ?: 0f
                    }
                    floatArray
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Error reading matrix: ${e.message}")
                    createIdentityMatrix()
                }
            } else {
                createIdentityMatrix()
            }

            // Вычисляем углы Эйлера
            val (pitch, yaw, roll) = EulerConverter.toEuler(rotationMatrix)

            // Вычисляем вектор взгляда
            val gazeVector = GazeCalculator.compute(landmarks, rotationMatrix)

            val eyeOrigins = GazeCalculator.eyeOrigins(landmarks)
            val pupilPositions = GazeCalculator.pupilPositions(landmarks)

            // Детектируем очки
            var glassesProb = 0f
            try {
                val blendshapesList = result.faceBlendshapes()
                if (blendshapesList.isPresent && blendshapesList.get().isNotEmpty()) {
                    val blendshapes = blendshapesList.get()[0]
                    glassesProb = detectGlassesFromBlendshapes(blendshapes)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error detecting glasses: ${e.message}")
            }

            // if we have mapped normalized screen coords, use them for drawing overlay
            val leftPupilScreen = mapped?.first
            val rightPupilScreen = mapped?.second

            // compute a common gaze target on screen (normalized) so rays converge
            var gazeTargetX = 0.5f
            var gazeTargetY = 0.5f
            try {
                if (leftPupilScreen != null && rightPupilScreen != null) {
                    val midX = (leftPupilScreen[0] + rightPupilScreen[0]) / 2f
                    val midY = (leftPupilScreen[1] + rightPupilScreen[1]) / 2f
                    // Keep target potentially outside screen so far gaze does not force early convergence.
                    val scale = 1.4f
                    gazeTargetX = midX + gazeVector[0] * scale
                    gazeTargetY = midY + gazeVector[1] * scale
                }
            } catch (_: Exception) {
            }

            _state.value = TrackerState(
                pitch = pitch,
                yaw = yaw,
                roll = roll,
                leftPupilX = leftPupilScreen?.getOrNull(0) ?: pupilPositions.first[0],
                leftPupilY = leftPupilScreen?.getOrNull(1) ?: pupilPositions.first[1],
                rightPupilX = rightPupilScreen?.getOrNull(0) ?: pupilPositions.second[0],
                rightPupilY = rightPupilScreen?.getOrNull(1) ?: pupilPositions.second[1],
                gazeTargetX = gazeTargetX,
                gazeTargetY = gazeTargetY,
                leftEyeOriginX = eyeOrigins.first[0],
                leftEyeOriginY = eyeOrigins.first[1],
                leftEyeOriginZ = eyeOrigins.first[2],
                rightEyeOriginX = eyeOrigins.second[0],
                rightEyeOriginY = eyeOrigins.second[1],
                rightEyeOriginZ = eyeOrigins.second[2],
                gazeX = gazeVector[0],
                gazeY = gazeVector[1],
                gazeZ = gazeVector[2],
                faceDetected = true,
                glassesProb = glassesProb
            )

            Log.d("MainViewModel", "Face: pitch=$pitch, yaw=$yaw, roll=$roll, glasses=$glassesProb")
        } catch (e: Exception) {
            Log.e("MainViewModel", "Error processing face: ${e.message}", e)
            _state.value = TrackerState(faceDetected = false)
        }
    }

    private fun createIdentityMatrix(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )

    private fun detectGlassesFromBlendshapes(blendshapes: Any): Float {
        return try {
            // Пытаемся получить категории
            val getCategoriesMethod = blendshapes.javaClass.getMethod("categories")
            val categories = getCategoriesMethod.invoke(blendshapes)

            // Получаем список категорий
            val sizeMethod = categories.javaClass.getMethod("size")
            val size = sizeMethod.invoke(categories) as Int

            var eyeClosureScore = 0f
            for (i in 0 until size) {
                val getMethod = categories.javaClass.getMethod("get", Int::class.javaPrimitiveType)
                val category = getMethod.invoke(categories, i)

                val categoryName = category.javaClass.getMethod("categoryName").invoke(category) as String
                val score = category.javaClass.getMethod("score").invoke(category) as Float

                // Проверяем признаки, характерные для очков
                if (categoryName.contains("eye", ignoreCase = true) &&
                    (categoryName.contains("glasses", ignoreCase = true) ||
                            categoryName.contains("shadow", ignoreCase = true))) {
                    eyeClosureScore += score
                }
            }

            (eyeClosureScore / 2f).coerceIn(0f, 1f)
        } catch (e: Exception) {
            Log.e("MainViewModel", "Error reading blendshapes: ${e.message}")
            0f
        }
    }

    fun startCamera(previewView: PreviewView, lifecycleOwner: LifecycleOwner) {
        camera?.bindToLifecycle(lifecycleOwner, previewView) { imageProxy, pv, isFront ->
            faceProcessor?.analyze(imageProxy, pv, isFront)
        }
    }

    fun onPermissionGranted() {
        // Разрешение получено
    }

    override fun onCleared() {
        super.onCleared()
        camera?.shutdown()
        faceProcessor?.close()
    }
}