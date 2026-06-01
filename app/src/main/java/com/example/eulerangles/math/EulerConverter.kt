package com.example.eulerangles.math

import kotlin.math.asin
import kotlin.math.atan2

object EulerConverter {
    /**
     * Преобразует 4x4 матрицу поворота (column-major) в углы Эйлера (Pitch, Yaw, Roll)
     * Конвенция: ZYX (внутренние вращения)
     * Возвращает углы в градусах
     */
    fun toEuler(matrix: FloatArray): Triple<Float, Float, Float> {
        // Matrix is column-major (OpenGL format)
        // Indices: matrix[0,1,2,3] = column 0
        //          matrix[4,5,6,7] = column 1
        //          matrix[8,9,10,11] = column 2
        //          matrix[12,13,14,15] = column 3

        val r00 = matrix[0]   // m00
        val r10 = matrix[1]   // m10
        val r20 = matrix[2]   // m20
        val r01 = matrix[4]   // m01
        val r11 = matrix[5]   // m11
        val r21 = matrix[6]   // m21
        val r02 = matrix[8]   // m02
        val r12 = matrix[9]   // m12
        val r22 = matrix[10]  // m22

        // Extract Euler angles from rotation matrix
        // Using ZYX convention (intrinsic rotations)
        val sinPitch = r20.coerceIn(-1.0f, 1.0f)
        val pitch = Math.toDegrees(asin(sinPitch.toDouble())).toFloat()

        val cosPitch = kotlin.math.sqrt(1.0 - sinPitch * sinPitch)
        val yaw = Math.toDegrees(
            atan2((-r10 / cosPitch).toDouble(), (r00 / cosPitch).toDouble())
        ).toFloat()
        val roll = Math.toDegrees(
            atan2((-r21 / cosPitch).toDouble(), (r22 / cosPitch).toDouble())
        ).toFloat()

        return Triple(pitch, yaw, roll)
    }

    /**
     * Преобразует матрицу поворота в кватернион
     */
    fun toQuaternion(matrix: FloatArray): FloatArray {
        val trace = matrix[0] + matrix[5] + matrix[10]
        val q = FloatArray(4)

        if (trace > 0) {
            val s = 0.5f / kotlin.math.sqrt(trace + 1.0f)
            q[3] = 0.25f / s
            q[0] = (matrix[6] - matrix[9]) * s
            q[1] = (matrix[8] - matrix[2]) * s
            q[2] = (matrix[1] - matrix[4]) * s
        } else {
            when {
                matrix[0] > matrix[5] && matrix[0] > matrix[10] -> {
                    val s = 2.0f * kotlin.math.sqrt(1.0f + matrix[0] - matrix[5] - matrix[10])
                    q[3] = (matrix[6] - matrix[9]) / s
                    q[0] = 0.25f * s
                    q[1] = (matrix[1] + matrix[4]) / s
                    q[2] = (matrix[2] + matrix[8]) / s
                }
                matrix[5] > matrix[10] -> {
                    val s = 2.0f * kotlin.math.sqrt(1.0f + matrix[5] - matrix[0] - matrix[10])
                    q[3] = (matrix[8] - matrix[2]) / s
                    q[0] = (matrix[1] + matrix[4]) / s
                    q[1] = 0.25f * s
                    q[2] = (matrix[6] + matrix[9]) / s
                }
                else -> {
                    val s = 2.0f * kotlin.math.sqrt(1.0f + matrix[10] - matrix[0] - matrix[5])
                    q[3] = (matrix[1] - matrix[4]) / s
                    q[0] = (matrix[2] + matrix[8]) / s
                    q[1] = (matrix[6] + matrix[9]) / s
                    q[2] = 0.25f * s
                }
            }
        }

        return q
    }
}