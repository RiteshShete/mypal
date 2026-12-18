package com.example.myapplication.sharing

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.example.myapplication.background.WorkScheduler
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.ResourceEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Adds one item to the inbox and queues its analysis. False if it could not be written. */
suspend fun saveShared(ctx: Context, payload: SharedPayload, source: String?): Boolean {
    val now = System.currentTimeMillis()
    val saved = runCatching {
        withContext(Dispatchers.IO) {
            AppDatabase.get(ctx).resources().insert(ResourceEntity(
                id = UUID.randomUUID().toString(), originalShareText = payload.text, canonicalUrl = payload.url,
                title = payload.title, contentType = payload.contentType, sourceApp = source,
                processingStatus = "pending", createdAt = now, updatedAt = now,
                enrichmentStatus = if (payload.url != null) "pending" else "skipped"))
        }
    }.isSuccess
    if (saved) WorkScheduler.enqueueAll(ctx)
    return saved
}

/** Saves the share to Room and finishes. No AI, no network, no model loading here. */
class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val payload = if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true)
            parseSharedText(intent.getStringExtra(Intent.EXTRA_TEXT), intent.getStringExtra(Intent.EXTRA_SUBJECT)) else null
        if (payload == null) {
            Toast.makeText(this, "Nothing to save (text and links only)", Toast.LENGTH_SHORT).show()
            finish(); return
        }
        val source = referrer?.takeIf { it.scheme == "android-app" }?.host
        lifecycleScope.launch {
            val saved = saveShared(this@ShareReceiverActivity, payload, source)
            Toast.makeText(this@ShareReceiverActivity, if (saved) "Saved to your learning inbox" else "Could not save", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
