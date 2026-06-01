package com.example.eulerangles.graphics

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI

class GazeRenderer : GLSurfaceView.Renderer {
    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    var leftEyeOrigin = floatArrayOf(-0.15f, 0.05f, 0.35f)
    var rightEyeOrigin = floatArrayOf(0.15f, 0.05f, 0.35f)
    var gazeVector = floatArrayOf(0f, 0f, 1f)
    var euler = Triple(0f, 0f, 0f)
    var hasGlasses = false

    private var program = 0
    private var positionHandle = 0
    private var colorHandle = 0
    private var mvpMatrixHandle = 0

    companion object {
        private val VERTEX_SHADER = """
            uniform mat4 uMVPMatrix;
            attribute vec4 vPosition;
            attribute vec4 vColor;
            varying vec4 vColorOut;
            void main() {
                gl_Position = uMVPMatrix * vPosition;
                vColorOut = vColor;
            }
        """.trimIndent()

        private val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec4 vColorOut;
            void main() {
                gl_FragColor = vColorOut;
            }
        """.trimIndent()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.1f, 0.1f, 0.15f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)

        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vertexShader)
            GLES20.glAttachShader(it, fragmentShader)
            GLES20.glLinkProgram(it)
        }

        positionHandle = GLES20.glGetAttribLocation(program, "vPosition")
        colorHandle = GLES20.glGetAttribLocation(program, "vColor")
        mvpMatrixHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")
    }

    private fun loadShader(type: Int, shaderCode: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, shaderCode)
            GLES20.glCompileShader(shader)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = width.toFloat() / height
        Matrix.perspectiveM(projectionMatrix, 0, 60f, ratio, 0.1f, 10f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        // Камера
        Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, 3f, 0f, 0f, 0f, 0f, 1f, 0f)

        // Применяем поворот головы
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.rotateM(modelMatrix, 0, euler.second, 0f, 1f, 0f) // Yaw
        Matrix.rotateM(modelMatrix, 0, euler.first, 1f, 0f, 0f)  // Pitch
        Matrix.rotateM(modelMatrix, 0, euler.third, 0f, 0f, 1f)  // Roll

        // MVP Matrix = Projection * View * Model
        val temp = FloatArray(16)
        Matrix.multiplyMM(temp, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, temp, 0)

        drawEyeGazeRays(mvpMatrix)

        if (hasGlasses) {
            drawGlasses(mvpMatrix)
        }
    }

    private fun drawEyeGazeRays(mvpMatrix: FloatArray) {
        drawEyeRay(leftEyeOrigin, floatArrayOf(1f, 1f, 0f, 1f), mvpMatrix)
        drawEyeRay(rightEyeOrigin, floatArrayOf(0.2f, 0.8f, 1f, 1f), mvpMatrix)
    }

    private fun drawEyeRay(origin: FloatArray, color: FloatArray, mvpMatrix: FloatArray) {
        val cameraPosition = floatArrayOf(0f, 0f, 3f)
        val direction = floatArrayOf(
            cameraPosition[0] - origin[0],
            cameraPosition[1] - origin[1],
            cameraPosition[2] - origin[2]
        )

        val length = kotlin.math.sqrt(
            direction[0] * direction[0] +
                direction[1] * direction[1] +
                direction[2] * direction[2]
        ).coerceAtLeast(0.0001f)

        val normalizedDirection = floatArrayOf(
            direction[0] / length,
            direction[1] / length,
            direction[2] / length
        )

        val rayLength = 1.8f
        val end = floatArrayOf(
            origin[0] + normalizedDirection[0] * rayLength,
            origin[1] + normalizedDirection[1] * rayLength,
            origin[2] + normalizedDirection[2] * rayLength
        )

        drawLine(
            floatArrayOf(origin[0], origin[1], origin[2], end[0], end[1], end[2]),
            color,
            mvpMatrix
        )
        drawPoint(origin, color, mvpMatrix)
        drawArrowhead(end, normalizedDirection, mvpMatrix)
    }

    private fun drawPoint(position: FloatArray, color: FloatArray, mvpMatrix: FloatArray) {
        val vertexBuffer = ByteBuffer.allocateDirect(3 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(position)
        vertexBuffer.position(0)

        GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glVertexAttrib4f(colorHandle, color[0], color[1], color[2], color[3])
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, 1)
        GLES20.glDisableVertexAttribArray(positionHandle)
    }

    private fun drawArrowhead(end: FloatArray, direction: FloatArray, mvpMatrix: FloatArray) {
        // Рисуем конус стрелки
        val coneLength = 0.2f
        val coneRadius = 0.08f
        val segments = 16

        // Кончик конуса
        val tip = floatArrayOf(
            end[0] + direction[0] * coneLength,
            end[1] + direction[1] * coneLength,
            end[2] + direction[2] * coneLength
        )

        // Основание конуса (круг)
        for (i in 0 until segments) {
            val angle = 2f * PI.toFloat() * i / segments
            val nextAngle = 2f * PI.toFloat() * (i + 1) / segments

            val x1 = end[0] + cos(angle) * coneRadius
            val y1 = end[1] + sin(angle) * coneRadius
            val z1 = end[2]

            val x2 = end[0] + cos(nextAngle) * coneRadius
            val y2 = end[1] + sin(nextAngle) * coneRadius
            val z2 = end[2]

            // Линии от основания к кончику
            drawLine(
                floatArrayOf(x1, y1, z1, tip[0], tip[1], tip[2]),
                floatArrayOf(1f, 0.5f, 0f, 1f),
                mvpMatrix
            )

            // Линии основания конуса
            drawLine(
                floatArrayOf(x1, y1, z1, x2, y2, z2),
                floatArrayOf(1f, 0.5f, 0f, 1f),
                mvpMatrix
            )
        }
    }

    private fun drawGlasses(mvpMatrix: FloatArray) {
        // Рисуем простые очки (два круга)
        val leftLens = floatArrayOf(-0.3f, 0.1f, 0.4f)
        val rightLens = floatArrayOf(0.3f, 0.1f, 0.4f)
        val lensRadius = 0.15f

        drawCircle(leftLens, lensRadius, floatArrayOf(0.3f, 0.3f, 0.3f, 0.5f), mvpMatrix)
        drawCircle(rightLens, lensRadius, floatArrayOf(0.3f, 0.3f, 0.3f, 0.5f), mvpMatrix)

        // Дужка между линзами
        drawLine(
            floatArrayOf(-0.15f, 0.1f, 0.4f, 0.15f, 0.1f, 0.4f),
            floatArrayOf(0.3f, 0.3f, 0.3f, 0.7f),
            mvpMatrix
        )

        // Боковые дужки очков
        drawLine(
            floatArrayOf(-0.3f - lensRadius, 0.1f, 0.4f, -0.5f, 0.05f, 0.35f),
            floatArrayOf(0.3f, 0.3f, 0.3f, 0.7f),
            mvpMatrix
        )
        drawLine(
            floatArrayOf(0.3f + lensRadius, 0.1f, 0.4f, 0.5f, 0.05f, 0.35f),
            floatArrayOf(0.3f, 0.3f, 0.3f, 0.7f),
            mvpMatrix
        )
    }

    private fun drawLine(points: FloatArray, color: FloatArray, mvpMatrix: FloatArray) {
        val vertexBuffer = ByteBuffer.allocateDirect(points.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(points)
        vertexBuffer.position(0)

        GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glVertexAttrib4f(colorHandle, color[0], color[1], color[2], color[3])
        GLES20.glLineWidth(2f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)
        GLES20.glDisableVertexAttribArray(positionHandle)
    }

    private fun drawCircle(center: FloatArray, radius: Float, color: FloatArray, mvpMatrix: FloatArray) {
        val segments = 24
        val vertices = FloatArray(segments * 3)
        for (i in 0 until segments) {
            val angle = 2 * PI * i / segments
            vertices[i * 3] = center[0] + radius * cos(angle).toFloat()
            vertices[i * 3 + 1] = center[1] + radius * sin(angle).toFloat()
            vertices[i * 3 + 2] = center[2]
        }

        val vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(vertices)
        vertexBuffer.position(0)

        GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glVertexAttrib4f(colorHandle, color[0], color[1], color[2], color[3])
        GLES20.glLineWidth(1.5f)
        GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, 0, segments)
        GLES20.glDisableVertexAttribArray(positionHandle)
    }
}