package com.example.eulerangles.math

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark

object GazeCalculator {
    fun pupilPositions(landmarks: List<NormalizedLandmark>): Pair<FloatArray, FloatArray> {
        if (landmarks.size <= 477) {
            return Pair(floatArrayOf(0.5f, 0.5f), floatArrayOf(0.5f, 0.5f))
        }

        val leftIris = irisCenter(landmarks, 468)
        val rightIris = irisCenter(landmarks, 473)

        return Pair(
            floatArrayOf(leftIris[0], leftIris[1]),
            floatArrayOf(rightIris[0], rightIris[1])
        )
    }

    fun eyeOrigins(landmarks: List<NormalizedLandmark>): Pair<FloatArray, FloatArray> {
        if (landmarks.size <= 477) {
            return Pair(floatArrayOf(0f, 0f, 0.4f), floatArrayOf(0f, 0f, 0.4f))
        }

        val leftIris = irisCenter(landmarks, 468)
        val rightIris = irisCenter(landmarks, 473)

        fun irisToWorld(iris: FloatArray): FloatArray {
            val x = (iris[0] - 0.5f) * 1.8f
            val y = (0.5f - iris[1]) * 1.8f
            val z = 0.4f - (iris[2] * 0.8f)
            return floatArrayOf(x, y, z)
        }

        return Pair(irisToWorld(leftIris), irisToWorld(rightIris))
    }

    fun compute(
        landmarks: List<NormalizedLandmark>,
        rotationMatrix: FloatArray
    ): FloatArray {
        if (landmarks.size <= 477) {
            return floatArrayOf(0f, 0f, 1f)
        }

        try {
            val leftIris = irisCenter(landmarks, 468)
            val rightIris = irisCenter(landmarks, 473)

            val leftEyeOuter = landmarks[33]
            val leftEyeInner = landmarks[133]
            val rightEyeInner = landmarks[362]
            val rightEyeOuter = landmarks[263]

            val leftEyeCenterX = (leftEyeOuter.x() + leftEyeInner.x()) / 2f
            // Use eyelids for vertical eye center; corner-based Y introduces a strong downward bias.
            val leftUpperLid = landmarks[159]
            val leftLowerLid = landmarks[145]
            val rightUpperLid = landmarks[386]
            val rightLowerLid = landmarks[374]

            val leftEyeCenterY = (leftUpperLid.y() + leftLowerLid.y()) / 2f
            val rightEyeCenterX = (rightEyeInner.x() + rightEyeOuter.x()) / 2f
            val rightEyeCenterY = (rightUpperLid.y() + rightLowerLid.y()) / 2f

            val leftEyeWidth = (leftEyeInner.x() - leftEyeOuter.x()).takeIf { kotlin.math.abs(it) > 0.0001f } ?: 1f
            val rightEyeWidth = (rightEyeOuter.x() - rightEyeInner.x()).takeIf { kotlin.math.abs(it) > 0.0001f } ?: 1f
            val leftEyeHeight = (leftLowerLid.y() - leftUpperLid.y()).takeIf { kotlin.math.abs(it) > 0.0001f } ?: 1f
            val rightEyeHeight = (rightLowerLid.y() - rightUpperLid.y()).takeIf { kotlin.math.abs(it) > 0.0001f } ?: 1f

            val leftOffsetX = (leftIris[0] - leftEyeCenterX) / leftEyeWidth
            val rightOffsetX = (rightIris[0] - rightEyeCenterX) / rightEyeWidth
            // In screen coords: iris above center => negative Y offset => ray goes up.
            val leftOffsetY = (leftIris[1] - leftEyeCenterY) / leftEyeHeight
            val rightOffsetY = (rightIris[1] - rightEyeCenterY) / rightEyeHeight

            val gazeX = -((leftOffsetX + rightOffsetX) / 2f)
            val gazeY = ((leftOffsetY + rightOffsetY) / 2f)
            val gazeZ = 1f

            return floatArrayOf(
                gazeX.coerceIn(-1f, 1f),
                gazeY.coerceIn(-1f, 1f),
                gazeZ
            )
        } catch (e: Exception) {
            e.printStackTrace()
            return floatArrayOf(0f, 0f, 1f)
        }
    }

    private fun irisCenter(landmarks: List<NormalizedLandmark>, startIndex: Int): FloatArray {
        var x = 0f
        var y = 0f
        var z = 0f
        for (offset in 0 until 5) {
            val landmark = landmarks[startIndex + offset]
            x += landmark.x()
            y += landmark.y()
            z += landmark.z()
        }

        return floatArrayOf(x / 5f, y / 5f, z / 5f)
    }
}