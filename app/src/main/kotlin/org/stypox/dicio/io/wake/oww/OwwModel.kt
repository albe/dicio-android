package org.stypox.dicio.io.wake.oww

import org.tensorflow.lite.Interpreter
import java.io.File

class OwwModel(
    melSpectrogramPath: File,
    embeddingPath: File,
    wakeWordPath: File
) : AutoCloseable {
    @Suppress("JoinDeclarationAndAssignment")
    private val melInterpreter: Interpreter
    private val embInterpreter: Interpreter
    private val wakeInterpreter: Interpreter

    private var accumulatedMelOutputs: Array<Array<FloatArray>> = Array(EMB_INPUT_COUNT) { arrayOf() }
    private var accumulatedEmbOutputs: Array<FloatArray> = Array(WAKE_INPUT_COUNT) { floatArrayOf() }

    // The last samples of the previous frame followed by the samples of the current one. Consecutive
    // mel windows must overlap, otherwise the audio between two frames is lost and the wake word
    // sounds sped up to the model.
    private val melInput = FloatArray(MEL_INPUT_COUNT)

    private var isClosed: Boolean = false // whether the model has just been closed

    init {
        melInterpreter = loadModel(melSpectrogramPath, intArrayOf(1, MEL_INPUT_COUNT))

        try {
            embInterpreter = loadModel(embeddingPath)
        } catch (t: Throwable) {
            melInterpreter.close()
            throw t
        }

        try {
            wakeInterpreter = loadModel(wakeWordPath)
        } catch (t: Throwable) {
            melInterpreter.close()
            embInterpreter.close()
            throw t
        }
    }

    /**
     * @param audio [FRAME_SIZE] new samples, as 16-bit PCM values converted to float **without**
     * normalizing them to [-1, 1], since that's what openWakeWord models are trained with
     */
    fun processFrame(audio: FloatArray): Float {
        synchronized(this) {
            if (isClosed) {
                // there must have been a synchronization error, don't do anything
                return 0.0f
            }

            if (audio.size != FRAME_SIZE) {
                throw IllegalArgumentException(
                    "OwwModel can only process audio frames of $FRAME_SIZE samples"
                )
            }

            melInput.copyInto(melInput, 0, FRAME_SIZE, MEL_INPUT_COUNT)
            audio.copyInto(melInput, MEL_CONTEXT_COUNT)

            val melOutput = Array(MEL_OUTPUT_COUNT) { FloatArray(MEL_FEATURE_SIZE) }
            melInterpreter.run(arrayOf(melInput), arrayOf(arrayOf(melOutput)))
            for (i in 0..<EMB_INPUT_COUNT) {
                accumulatedMelOutputs[i] = if (i < EMB_INPUT_COUNT - MEL_OUTPUT_COUNT) {
                    accumulatedMelOutputs[i + MEL_OUTPUT_COUNT]
                } else {
                    melOutput[i - EMB_INPUT_COUNT + MEL_OUTPUT_COUNT]
                        .map { floatArrayOf((it / 10.0f) + 2.0f) }
                        .toTypedArray()
                }
            }
            //println("melOutput[0]=${melOutput[0][0]}")
            if (accumulatedMelOutputs[0].isEmpty()) {
                return 0.0f // not fully initialized yet
            }

            val embOutput = Array(EMB_OUTPUT_COUNT) { FloatArray(EMB_FEATURE_SIZE) }
            embInterpreter.run(arrayOf(accumulatedMelOutputs), arrayOf(arrayOf(embOutput)))
            for (i in 0..<WAKE_INPUT_COUNT) {
                accumulatedEmbOutputs[i] = if (i < WAKE_INPUT_COUNT - EMB_OUTPUT_COUNT) {
                    accumulatedEmbOutputs[i + EMB_OUTPUT_COUNT]
                } else {
                    @Suppress("KotlinConstantConditions")
                    embOutput[i - WAKE_INPUT_COUNT + EMB_OUTPUT_COUNT]
                }
            }
            //println("embOutput[0]=${embOutput[0][0]}")
            if (accumulatedEmbOutputs[0].isEmpty()) {
                return 0.0f // not fully initialized yet
            }

            val wakeOutput = FloatArray(1)
            wakeInterpreter.run(arrayOf(accumulatedEmbOutputs), arrayOf(wakeOutput))
            return wakeOutput[0]
        }
    }


    override fun close() {
        synchronized(this) {
            isClosed = true
            melInterpreter.close()
            embInterpreter.close()
            wakeInterpreter.close()
        }
    }

    companion object {
        // mel model shape is [1,x] -> [1,1,floor((x-512)/160)+1,32]
        // same values as in the streaming implementation of openWakeWord (AudioFeatures in utils.py)
        const val FRAME_SIZE = 160 * 8 // 1280 new samples @ 16kHz = 80ms
        const val MEL_CONTEXT_COUNT = 160 * 3 // samples from the previous frame
        const val MEL_INPUT_COUNT = MEL_CONTEXT_COUNT + FRAME_SIZE
        const val MEL_OUTPUT_COUNT = (MEL_INPUT_COUNT - 512) / 160 + 1 // formula obtained empirically
        const val MEL_FEATURE_SIZE = 32 // also the size of features received by the emb model

        // emb model shape is [1,76,32,1] -> [1,1,1,96]
        const val EMB_INPUT_COUNT = 76 // hardcoded in the model
        const val EMB_OUTPUT_COUNT = 1
        const val EMB_FEATURE_SIZE = 96 // also the size of features received by the wake model

        // wake model shape is [1,16,96] -> [1,1]
        const val WAKE_INPUT_COUNT = 16 // hardcoded in the model

        private fun loadModel(modelPath: File, inputDims: IntArray? = null): Interpreter {
            val interpreter = Interpreter(modelPath)

            if (inputDims != null) {
                interpreter.resizeInput(0, inputDims)
            }

            interpreter.allocateTensors()
            return interpreter
        }
    }
}

