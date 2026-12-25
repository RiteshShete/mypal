package com.example.myapplication

import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.myapplication.background.WorkScheduler
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.ui.theme.ThemeMode
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Widget buttons that start something. Reopening the app from Recents must not, say, turn the microphone on again. */
private val ONE_SHOT = setOf("voice", "addtask", "savelink")

class MainActivity : ComponentActivity() {
    private var openRequest by mutableStateOf<OpenRequest?>(null)

    // Tapped a reminder while the app was open: navigate in place (no restart, no flicker, scroll positions kept).
    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); setIntent(intent); openRequest = requestFrom(intent) }

    private fun requestFrom(i: android.content.Intent?): OpenRequest {
        // reopened from Recents: the notification was dealt with already, so do not pop its dialog again
        val fresh = i != null && i.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        val id = i?.getStringExtra("id")?.takeIf { fresh }
        id?.let { com.example.myapplication.reminders.dismissNotification(this, it) } // action buttons do not dismiss it by themselves
        return OpenRequest(i?.getStringExtra("open")?.takeIf { fresh || it !in ONE_SHOT }, id, i?.getStringExtra("item"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WorkScheduler.enqueueAll(this) // force-stop/reboot can drop queued work; Room holds the real queue
        // One-time rules-only scan of items saved before events existed; the Events screen has a button to repeat it.
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        if (!prefs.getBoolean("events_rescanned_2", false)) lifecycleScope.launch(Dispatchers.IO) {
            runCatching { com.example.myapplication.events.rescanEvents(this@MainActivity) }.onSuccess { prefs.edit().putBoolean("events_rescanned_2", true).apply() }
        }
        if (!prefs.getBoolean("events_details_queued", false)) { WorkScheduler.enqueueEventDetails(this); prefs.edit().putBoolean("events_details_queued", true).apply() }
        com.example.myapplication.reminders.ensureChannels(this)
        lifecycleScope.launch(Dispatchers.IO) { com.example.myapplication.reminders.reconcileReminders(this@MainActivity) } // force-stop can drop queued work; Room is the source of truth
        lifecycleScope.launch(Dispatchers.IO) { runCatching { com.example.myapplication.widgets.publishWidgetPreviews(this@MainActivity) } } // only pictures in the widget picker
        if (openRequest == null) openRequest = requestFrom(intent)
        setContent {
            var mode by remember { mutableStateOf(ThemeMode.load(this)) }
            val dark = mode.isDark(isSystemInDarkTheme())
            // Re-style system bars when the user forces a mode that differs from the system's.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            MyApplicationTheme(darkTheme = dark) {
                AppRoot(mode, { mode = it; it.save(this); lifecycleScope.launch(Dispatchers.IO) { com.example.myapplication.widgets.refreshWidgets(this@MainActivity) } }, openRequest)
            }
        }
    }
}

// Throwaway Phase 1 spike UI: download model, run the three benchmark prompts.
@Composable
fun SpikeScreen(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(if (SpikeModel.isReady(ctx)) "Model ready" else "Model missing (sideload Gemma into files/models)") }
    var logText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun run(label: String, block: () -> Unit) {
        busy = true; status = label
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching(block) }
            status = r.exceptionOrNull()?.let { "Failed: ${it::class.simpleName}: ${it.message}" }
                ?: if (SpikeModel.isReady(ctx)) "Model ready" else "Model missing (sideload Gemma into files/models)"
            busy = false
        }
    }
    Column(modifier.padding(16.dp)) {
        Text(status)
        Row {
            Button(enabled = !busy && SpikeModel.isReady(ctx), onClick = {
                run("Running benchmark...") { runBenchmark(ctx) { logText += it + "\n" } }
            }) { Text("Benchmark") }
        }
        Text(logText, modifier = Modifier.verticalScroll(rememberScrollState()))
    }
}
