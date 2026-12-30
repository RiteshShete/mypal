package com.example.myapplication.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import expo.modules.kotlin.exception.CodedException
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private const val MODEL = "models/Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm" // where the Kotlin app saved it
private const val SIZE = 584_417_280L

/** The AI on the phone. Android only: the iPhone version of the engine comes later. */
class AiModule : Module() {
    private val one = Mutex() // the model takes about 1 GB of memory, so never two at a time

    override fun definition() = ModuleDefinition {
        Name("PalAi")

        AsyncFunction("ask") Coroutine { system: String, question: String ->
            val ctx = appContext.reactContext ?: throw Exceptions.ReactContextLost()
            val model = File(ctx.filesDir, MODEL)
            if (model.length() != SIZE) throw CodedException("The AI model isn't installed")
            one.withLock {
                withContext(Dispatchers.Default) {
                    Engine(EngineConfig(modelPath = model.path, backend = Backend.CPU(), cacheDir = ctx.cacheDir.path)).use { engine ->
                        engine.initialize()
                        engine.createConversation(ConversationConfig(systemInstruction = Contents.of(system), samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.2)))
                            .use { it.sendMessage(question).toString() }
                    }
                }
            }
        }
    }
}
