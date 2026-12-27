package com.example.myapplication.background

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.myapplication.ai.AnalysisOutcome
import com.example.myapplication.ai.analyseResource
import com.example.myapplication.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.myapplication.metadata.FetchResult
import com.example.myapplication.metadata.fetchMetadata

private const val BATCH = 3
private const val MAX_ATTEMPTS = 3

object WorkScheduler {
    /** Both stages; each is unique work, so calling this repeatedly (share, app open) is cheap and never duplicates. */
    fun enqueueAll(ctx: Context) { enqueue(ctx); enqueueAnalysis(ctx) }

    /** Local model, so the same battery/storage gates as analysis; unique work so repeated taps never stack. */
    fun enqueueEventDetails(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<EventDetailsWorker>()
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build()).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("fill-event-details", ExistingWorkPolicy.KEEP, req)
    }

    // Analysis is local-only (no network) but battery/storage aware. Model is loaded inside the worker, never in the share receiver.
    fun enqueueAnalysis(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<AnalysisWorker>()
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("analyse-resources", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    // Unique work, appended if one is running, so repeated shares never stack parallel workers. Room stays the source of truth.
    fun enqueue(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<ResourceProcessingWorker>()
            .setConstraints(Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED) // this stage fetches page metadata; Phase 4 analysis will use a separate no-network stage
                .setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("process-resources", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }
}

/** Phase 3: fetches page metadata for up to BATCH pending links per run. Idempotent: state is persisted per item. */
class ResourceProcessingWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val dao = AppDatabase.get(ctx).resources()
        var transientFailure = false
        for (r in dao.pendingEnrichment(BATCH)) {
            val url = r.canonicalUrl ?: continue
            val attempts = r.enrichmentAttempts + 1
            val now = System.currentTimeMillis()
            val next = when (val res = fetchMetadata(url)) {
                is FetchResult.Ok -> r.copy(
                    title = r.title ?: res.meta.title, description = res.meta.description,
                    publisher = res.meta.publisher, thumbnailUrl = res.meta.thumbnailUrl, enrichmentStatus = "done")
                is FetchResult.Incomplete -> r.copy(enrichmentStatus = "incomplete")
                is FetchResult.Retry -> {
                    transientFailure = true
                    r.copy(enrichmentStatus = if (attempts >= MAX_ATTEMPTS) "failed" else "pending")
                }
            }
            dao.update(next.copy(enrichmentAttempts = attempts, updatedAt = now))
        }
        WorkScheduler.enqueueAnalysis(ctx) // items whose enrichment finished (or that have no link) can be analysed now
        if (transientFailure) return Result.retry() // WorkManager applies backoff
        if (dao.countPendingEnrichment() > 0) WorkScheduler.enqueue(ctx)
        return Result.success()
    }
}

/** Fills organiser, venue and other still-empty details of stored events with the local model. No-op without a model. */
class EventDetailsWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { withContext(Dispatchers.IO) { com.example.myapplication.ai.fillEventDetails(ctx) }; return Result.success() }
}

/** Phase 4: analyses one pending item per run with the local model, then chains itself while more are waiting. */
class AnalysisWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val dao = AppDatabase.get(ctx).resources()
        val next = dao.nextToAnalyse() ?: return Result.success()
        val outcome = withContext(Dispatchers.IO) { analyseResource(ctx, next.id) }
        return when (outcome) {
            AnalysisOutcome.NO_MODEL -> Result.success() // nothing can run until the model file exists; retried on next app open/share
            AnalysisOutcome.RETRY -> Result.retry()
            else -> { if (dao.countToAnalyse() > 0) WorkScheduler.enqueueAnalysis(ctx); Result.success() }
        }
    }
}
