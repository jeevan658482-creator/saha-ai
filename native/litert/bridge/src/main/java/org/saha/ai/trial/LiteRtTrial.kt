package org.saha.ai.trial

import android.os.Looper
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Isolated optional trial, compiled separately. No server, downloads, tools or stored history. */
object LiteRtTrial {
    private val busy = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    @Volatile private var active: Conversation? = null

    @JvmStatic
    fun infer(privateModels: File, selectedModel: File, cacheDirectory: File, prompt: String): String {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Use a background worker." }
        require(prompt.isNotBlank() && prompt.toByteArray(Charsets.UTF_8).size <= 8192)
        val model = selectedModel.canonicalFile
        require(model.parentFile == privateModels.canonicalFile &&
            model.isFile && model.name.endsWith(".litertlm") &&
            model.length() in 1L..(2L * 1024 * 1024 * 1024)) {
            "Choose an explicitly imported local LiteRT-LM model."
        }
        require(cacheDirectory.isDirectory && cacheDirectory.canWrite())
        check(busy.compareAndSet(false, true)) { "Another local trial is running." }
        cancelled.set(false)
        try {
            val config = EngineConfig(
                modelPath = model.absolutePath,
                backend = Backend.CPU(),
                maxNumTokens = 1024,
                cacheDir = cacheDirectory.absolutePath,
            )
            return Engine(config).use { engine ->
                engine.initialize()
                check(!cancelled.get()) { "Local trial cancelled." }
                engine.createConversation(ConversationConfig(
                    automaticToolCalling = false,
                    maxOutputToken = 96,
                )).use { conversation ->
                    active = conversation
                    try {
                        check(!cancelled.get()) { "Local trial cancelled." }
                        val answer = conversation.sendMessage(prompt).toString()
                        check(!cancelled.get() && answer.isNotBlank()) { "Local trial cancelled or returned no text." }
                        answer
                    } finally {
                        active = null
                    }
                }
            }
        } finally {
            active = null
            busy.set(false)
        }
    }

    @JvmStatic
    fun cancel() {
        cancelled.set(true)
        try { active?.cancelProcess() } catch (_: IllegalStateException) { /* completed concurrently */ }
    }
}
