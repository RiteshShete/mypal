package com.example.myapplication.ai

import android.content.Context
import com.example.myapplication.SpikeModel
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.events.buildEvent
import com.example.myapplication.events.buildEventPrompt
import com.example.myapplication.events.detectEventKind
import com.example.myapplication.events.eventCorpus
import com.example.myapplication.events.keepingUserState
import com.example.myapplication.events.parseEventFields
import com.example.myapplication.recommendations.recordTopicEvidence
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig

private const val MAX_ATTEMPTS = 2

enum class AnalysisOutcome { DONE, SKIPPED, RETRY, FAILED, NO_MODEL }

internal val inferenceLock = Any() // one inference at a time, across the worker, "Analyse now" and chat

/**
 * Analyses one resource and persists the result. Blocking: call from a background dispatcher.
 * The engine is created per call and closed afterwards so the model is never kept in RAM while idle.
 */
fun analyseResource(ctx: Context, id: String): AnalysisOutcome = synchronized(inferenceLock) {
    val dao = AppDatabase.get(ctx).resources()
    val r = kotlinx.coroutines.runBlocking { dao.get(id) } ?: return AnalysisOutcome.FAILED
    if (r.processingStatus != "pending") return AnalysisOutcome.DONE // idempotent: already handled
    val now = System.currentTimeMillis()
    fun save(n: ResourceEntity) = kotlinx.coroutines.runBlocking { dao.update(n.copy(updatedAt = now)) }

    if (!hasEnoughEvidence(r)) { save(r.copy(processingStatus = "skipped")); return AnalysisOutcome.SKIPPED }
    if (!SpikeModel.isReady(ctx)) return AnalysisOutcome.NO_MODEL // stays pending until a model is installed

    val attempts = r.analysisAttempts + 1
    val eventKind = detectEventKind(eventCorpus(r), com.example.myapplication.events.isoDay(r.createdAt)) // rules only: cheap, no model
    val generated = runCatching { generate(ctx, r, eventKind) }.getOrNull()
    val analysis = generated?.analysis
    if (analysis == null) {
        val failed = attempts >= MAX_ATTEMPTS
        save(r.copy(analysisAttempts = attempts, processingStatus = if (failed) "failed" else "pending"))
        return if (failed) AnalysisOutcome.FAILED else AnalysisOutcome.RETRY
    }
    save(r.copy(
        aiSummary = analysis.summary, topicsJson = toJsonArray(analysis.topics), keyPointsJson = toJsonArray(analysis.keyPoints),
        analysisBasis = analysisBasisFor(r), analysisAttempts = attempts, processingStatus = "complete"))
    if (eventKind == null) kotlinx.coroutines.runBlocking { recordTopicEvidence(ctx, analysis.topics) } // saving an event is not evidence you want to study its topic
    if (eventKind != null && kotlinx.coroutines.runBlocking { AppDatabase.get(ctx).events().get(r.id)?.userSet } != true) { // never override the user's own choice
    // a failed event pass never fails the analysis: rule-extracted fields are still stored
        val withSummary = r.copy(aiSummary = analysis.summary)
        val llm = generated?.eventRaw?.let { parseEventFields(it, eventCorpus(r)) }
        kotlinx.coroutines.runBlocking {
            val events = AppDatabase.get(ctx).events()
            events.upsert(buildEvent(withSummary, eventKind, llm, now).keepingUserState(events.get(r.id))) // re-analysis must not forget attendance or reflections
            com.example.myapplication.reminders.reconcileReminders(ctx) // dates may have changed
        }
    }
    return AnalysisOutcome.DONE
}

private fun ask(engine: Engine, prompt: String) = engine.createConversation(ConversationConfig(
    systemInstruction = Contents.of(SYSTEM_PROMPT),
    samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.2),
)).use { it.sendMessage(prompt).toString() }

/**
 * Re-reads stored events with the event prompt only (no summary pass) and fills details that are still null.
 * Existing values are never overwritten, and every model value is grounded in the item's own text. One engine session for the batch.
 * Returns the number of events changed, or -1 when no model is installed.
 */
fun fillEventDetails(ctx: Context): Int = synchronized(inferenceLock) {
    if (!SpikeModel.isReady(ctx)) return -1
    val db = AppDatabase.get(ctx)
    val todo = kotlinx.coroutines.runBlocking { db.events().needingDetails().mapNotNull { e -> db.resources().get(e.resourceId)?.let { it to e } } }
    if (todo.isEmpty()) return 0
    var changed = 0
    val cfg = EngineConfig(modelPath = SpikeModel.file(ctx).path, backend = Backend.CPU(), cacheDir = ctx.cacheDir.path)
    Engine(cfg).use { engine ->
        engine.initialize()
        for ((r, e) in todo) {
            val llm = runCatching { ask(engine, buildEventPrompt(r, e.kind)) }.getOrNull()?.let { parseEventFields(it, eventCorpus(r)) } ?: continue
            val merged = e.copy(
                name = e.name ?: llm.name, organiser = e.organiser ?: llm.organiser, venue = e.venue ?: llm.venue, city = e.city ?: llm.city,
                audience = e.audience ?: llm.audience, speakersJson = e.speakersJson ?: llm.speakers.takeIf { it.isNotEmpty() }?.let(::toJsonArray))
            if (merged != e) { // keep the "not stated" list honest: re-derive it from the merged fields
                kotlinx.coroutines.runBlocking { db.events().upsert(merged.copy(missingJson = toJsonArray(com.example.myapplication.events.missingFor(merged, false)))) }
                changed++
            }
        }
    }
    return changed
}

private class Generated(val analysis: Analysis, val eventRaw: String?)

/**
 * First answer, then at most one repair attempt; null means unusable output (never loops).
 * For detected events a second prompt runs in the same engine session, so the model is still loaded only once.
 */
private fun generate(ctx: Context, r: ResourceEntity, eventKind: String?): Generated? {
    val cfg = EngineConfig(modelPath = SpikeModel.file(ctx).path, backend = Backend.CPU(), cacheDir = ctx.cacheDir.path)
    return Engine(cfg).use { engine ->
        engine.initialize()
        fun ask(prompt: String) = ask(engine, prompt)
        val first = ask(buildAnalysisPrompt(r))
        val analysis = parseAnalysis(first) ?: parseAnalysis(ask(buildRepairPrompt(first))) ?: return@use null
        Generated(analysis, eventKind?.let { k -> runCatching { ask(buildEventPrompt(r, k)) }.getOrNull() })
    }
}
