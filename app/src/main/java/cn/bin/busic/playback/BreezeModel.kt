package cn.bin.busic.playback

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.res.AssetManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

internal class BreezeModel(assets: AssetManager) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 3))
        options.setInterOpNumThreads(1)
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        options.addConfigEntry("session.intra_op.allow_spinning", "0")
        environment.createSession(assets.open(ASSET_PATH).use { it.readBytes() }, options)
    }
    private val inputs = LinkedHashMap<String, OnnxTensor>()
    private val outputs = LinkedHashMap<String, OnnxTensor>()
    private val states = ArrayList<Pair<FloatBuffer, FloatBuffer>>()
    val spectrum: FloatBuffer
    val stems: FloatBuffer

    init {
        try {
            val inputInfo = session.inputInfo
            val outputInfo = session.outputInfo
            check(inputInfo.size == 29 && outputInfo.size == 29)
            fun inputShape(name: String) = floatShape(inputInfo.getValue(name).info as TensorInfo)
            fun outputShape(name: String) = floatShape(outputInfo.getValue(name).info as TensorInfo)

            val spectrumShape = inputShape("input_1")
            val stemShape = outputShape("Identity")
            check(spectrumShape.contentEquals(longArrayOf(1, 8, 4, 1024)))
            check(stemShape.contentEquals(longArrayOf(1, 8, 16, 1024)))
            spectrum = bind(inputs, "input_1", spectrumShape)
            stems = bind(outputs, "Identity", stemShape)
            for (index in 1..28) {
                val input = "input_${index + 1}"
                val output = "Identity_$index"
                val shape = inputShape(input)
                check(shape.contentEquals(outputShape(output)))
                states.add(bind(inputs, input, shape) to bind(outputs, output, shape))
            }
        } catch (failure: Throwable) {
            runCatching { close() }
            throw failure
        }
    }

    fun reset() {
        for ((input, _) in states) {
            for (i in 0 until input.capacity()) input.put(i, 0f)
        }
    }

    fun run() {
        session.run(inputs, outputs).close()
        for ((input, output) in states) {
            output.clear()
            input.clear()
            input.put(output)
            input.clear()
            output.clear()
        }
    }

    override fun close() {
        try {
            inputs.values.forEach { it.close() }
            outputs.values.forEach { it.close() }
        } finally {
            session.close()
        }
    }

    private fun floatShape(info: TensorInfo): LongArray {
        check(info.type == OnnxJavaType.FLOAT)
        return info.shape
    }

    private fun bind(
        tensors: MutableMap<String, OnnxTensor>,
        name: String,
        shape: LongArray
    ): FloatBuffer {
        val samples = shape.fold(1L, Math::multiplyExact)
        val buffer = ByteBuffer.allocateDirect(Math.toIntExact(samples * Float.SIZE_BYTES))
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        tensors[name] = OnnxTensor.createTensor(environment, buffer, shape)
        return buffer
    }

    companion object {
        // Breeze (FourStem) from Cirro-alpha63.APK, SHA-256 b21bff58ac453a3b7716828938aab135281bedf206627d422762f46a6cd9e87a.
        private const val ASSET_PATH = "sing/mss-model.onnx"
    }
}
