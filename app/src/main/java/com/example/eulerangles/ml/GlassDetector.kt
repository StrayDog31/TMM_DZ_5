package com.example.eulerangles.ml//package com.example.eulerangles.ml
//
//import android.content.Context
//import android.graphics.Bitmap
//import org.tensorflow.lite.Interpreter
//import org.tensorflow.lite.support.image.TensorImage
//import org.tensorflow.lite.support.image.ImageProcessor
//import org.tensorflow.lite.support.image.ops.ResizeOp
//import org.tensorflow.lite.support.image.ops.ResizeOp.ResizeMethod.BILINEAR
//import java.io.FileInputStream
//import java.nio.MappedByteBuffer
//import java.nio.channels.FileChannel
//
//class GlassesDetector(context: Context, assetName: String = "glasses.tflite") {
//    private val interpreter = Interpreter(loadModel(context, assetName))
//    private val imageProcessor = ImageProcessor.Builder()
//        .add(ResizeOp(128, 128, BILINEAR))
//        .build()
//
//    fun predict(bitmap: Bitmap): Float {
//        val tensorImage = imageProcessor.process(TensorImage.fromBitmap(bitmap))
//        val input = tensorImage.buffer.array()
//        val output = Array(1) { FloatArray(2) }
//        interpreter.run(arrayOf(input), output)
//        return output[0][1] // вероятность наличия очков
//    }
//
//    private fun loadModel(context: Context, path: String): MappedByteBuffer {
//        val fd = context.assets.openFd(path)
//        val stream = FileInputStream(fd.fileDescriptor)
//        val channel = stream.channel
//        return channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
//    }
//
//    fun close() = interpreter.close()
//}