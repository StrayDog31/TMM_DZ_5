package com.example.eulerangles

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.max
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var hasCameraPermission by mutableStateOf(false)

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
        if (isGranted) {
            Toast.makeText(this, "Камера включена", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Доступ к камере запрещен", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        hasCameraPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

        if (!hasCameraPermission) {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            MainScreen(
                viewModel = vm,
                hasCameraPermission = hasCameraPermission,
                onRequestPermission = { requestPermissionLauncher.launch(Manifest.permission.CAMERA) }
            )
        }
    }
}

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Инициализация камеры
    LaunchedEffect(Unit) {
        viewModel.init(context, lifecycleOwner)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (hasCameraPermission) {
            // Камера - ВАЖНО: previewView должен быть первым
            AndroidView(
                factory = { ctx ->
                    androidx.camera.view.PreviewView(ctx).apply {
                        implementationMode = androidx.camera.view.PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = androidx.camera.view.PreviewView.ScaleType.FILL_CENTER
                        post { viewModel.startCamera(this, lifecycleOwner) }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Нет доступа к камере", color = Color.White)
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onRequestPermission) {
                    Text("Разрешить камеру")
                }
            }
        }

        if (hasCameraPermission) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (state.faceDetected) {
                    val leftStart = Offset(state.leftPupilX * size.width, state.leftPupilY * size.height)
                    val rightStart = Offset(state.rightPupilX * size.width, state.rightPupilY * size.height)

                    val target = Offset(state.gazeTargetX * size.width, state.gazeTargetY * size.height)

                    val mid = Offset((leftStart.x + rightStart.x) / 2f, (leftStart.y + rightStart.y) / 2f)
                    val toTarget = Offset(target.x - mid.x, target.y - mid.y)
                    val targetDist = sqrt(toTarget.x * toTarget.x + toTarget.y * toTarget.y)

                    val nearDistance = size.minDimension * 0.18f
                    val farDistance = size.minDimension * 0.55f
                    // Near target => stronger convergence, far target => more parallel rays.
                    val convergeWeight = ((farDistance - targetDist) / max(1f, (farDistance - nearDistance))).coerceIn(0f, 1f)

                    fun normalize(v: Offset): Offset {
                        val len = sqrt(v.x * v.x + v.y * v.y)
                        return if (len > 1e-3f) Offset(v.x / len, v.y / len) else Offset(0f, -1f)
                    }

                    val dir = normalize(toTarget)
                    val parallelRayLen = size.minDimension * 0.62f
                    val extraLen = size.minDimension * 0.22f

                    fun mix(a: Offset, b: Offset, t: Float): Offset =
                        Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

                    fun adaptiveEnd(start: Offset): Offset {
                        val toNearTarget = Offset(target.x - start.x, target.y - start.y)
                        val nearLen = sqrt(toNearTarget.x * toNearTarget.x + toNearTarget.y * toNearTarget.y)
                        val convergeEnd = if (nearLen > 1e-3f) {
                            val ux = toNearTarget.x / nearLen
                            val uy = toNearTarget.y / nearLen
                            Offset(start.x + ux * (nearLen + extraLen), start.y + uy * (nearLen + extraLen))
                        } else {
                            start
                        }

                        val parallelEnd = Offset(
                            start.x + dir.x * parallelRayLen,
                            start.y + dir.y * parallelRayLen
                        )

                        return mix(parallelEnd, convergeEnd, convergeWeight)
                    }

                    val leftEnd = adaptiveEnd(leftStart)
                    val rightEnd = adaptiveEnd(rightStart)

                    drawLine(color = Color.Yellow, start = leftStart, end = leftEnd, strokeWidth = 6f)
                    drawCircle(color = Color.Yellow, radius = 8f, center = leftStart, style = Stroke(width = 4f))

                    drawLine(color = Color.Cyan, start = rightStart, end = rightEnd, strokeWidth = 6f)
                    drawCircle(color = Color.Cyan, radius = 8f, center = rightStart, style = Stroke(width = 4f))

                    if (convergeWeight > 0.15f) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.6f),
                            radius = 7f,
                            center = target,
                            style = Stroke(width = 2f)
                        )
                    }

                    // More expressive local coordinate grids (rotated by roll)
                    val axisLen = 52f
                    val rollRad = Math.toRadians(state.roll.toDouble())
                    val cx = cos(rollRad).toFloat()
                    val sx = sin(rollRad).toFloat()

                    val xVec = Offset(cx * axisLen, sx * axisLen)
                    val yVec = Offset(-sx * axisLen, cx * axisLen)

                    fun drawEyeGrid(center: Offset) {
                        val gridRadius = 42f
                        drawCircle(
                            color = Color.White.copy(alpha = 0.5f),
                            radius = gridRadius,
                            center = center,
                            style = Stroke(width = 2f)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.35f),
                            radius = gridRadius * 0.66f,
                            center = center,
                            style = Stroke(width = 1.5f)
                        )

                        drawLine(color = Color.Red, start = center - xVec, end = center + xVec, strokeWidth = 4f)
                        drawLine(color = Color.Green, start = center - yVec, end = center + yVec, strokeWidth = 4f)

                        val xUnit = normalize(xVec)
                        val yUnit = normalize(yVec)
                        val tickStep = axisLen / 4f
                        val tickLen = 8f
                        for (i in 1..3) {
                            val t = tickStep * i
                            val p1 = Offset(center.x + xUnit.x * t, center.y + xUnit.y * t)
                            val p2 = Offset(center.x - xUnit.x * t, center.y - xUnit.y * t)
                            drawLine(
                                color = Color.Red.copy(alpha = 0.75f),
                                start = Offset(p1.x - yUnit.x * tickLen, p1.y - yUnit.y * tickLen),
                                end = Offset(p1.x + yUnit.x * tickLen, p1.y + yUnit.y * tickLen),
                                strokeWidth = 2f
                            )
                            drawLine(
                                color = Color.Red.copy(alpha = 0.75f),
                                start = Offset(p2.x - yUnit.x * tickLen, p2.y - yUnit.y * tickLen),
                                end = Offset(p2.x + yUnit.x * tickLen, p2.y + yUnit.y * tickLen),
                                strokeWidth = 2f
                            )
                        }
                    }

                    drawEyeGrid(leftStart)
                    drawEyeGrid(rightStart)
                }
            }
        }

        if (hasCameraPermission && state.faceDetected) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 36.dp)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Euler angles (deg)",
                    color = Color.White
                )
                Text(
                    text = "Pitch (X): ${"%.1f".format(state.pitch)}°",
                    color = Color.White
                )
                Text(
                    text = "Yaw (Y): ${"%.1f".format(state.yaw)}°",
                    color = Color.White
                )
                Text(
                    text = "Roll (Z): ${"%.1f".format(state.roll)}°",
                    color = Color.White
                )
            }
        }

        // Debug текст
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
                .background(Color.Black.copy(alpha = 0.7f))
                .padding(8.dp)
        ) {
            Text(
                text = "Pitch: ${state.pitch.toInt()}° | Yaw: ${state.yaw.toInt()}° | Roll: ${state.roll.toInt()}°",
                color = Color.White
            )
            Text(
                text = "Gaze: [${"%.2f".format(state.gazeX)}, ${"%.2f".format(state.gazeY)}, ${"%.2f".format(state.gazeZ)}]",
                color = Color.White
            )
            Text(
                text = "Face detected: ${if (state.faceDetected) "Yes" else "No"}",
                color = if (state.faceDetected) Color.Green else Color.Red
            )
            Text(
                text = "Pupils: L(${"%.2f".format(state.leftPupilX)}, ${"%.2f".format(state.leftPupilY)}) R(${"%.2f".format(state.rightPupilX)}, ${"%.2f".format(state.rightPupilY)})",
                color = Color.White
            )
            Text(
                text = "Glasses prob: ${"%.2f".format(state.glassesProb)}",
                color = Color.White
            )
        }
    }
}