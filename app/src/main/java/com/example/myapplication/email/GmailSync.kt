package com.example.myapplication.email

import android.content.Context
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EmailAccountEntity
import com.example.myapplication.data.EmailEntity
import java.util.concurrent.TimeUnit
import javax.mail.AuthenticationFailedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val WORK = "gmail-sync"
private const val SYNC_HOURS = 6L
private val lock = Mutex() // connect, sync and disconnect never overlap, so a running sync cannot bring back deleted mail

private const val UNREACHABLE = "Couldn't reach Gmail. Check your connection and try again."

private fun explain(e: Exception, signInFailed: String) = if (e is AuthenticationFailedException) signInFailed else UNREACHABLE

private suspend fun store(ctx: Context, address: String, secret: String, f: Fetched) {
    val db = AppDatabase.get(ctx)
    val rows = f.mails.map { EmailEntity(it.messageId, it.uid, Vault.encrypt(it.sender), Vault.encrypt(it.subject), it.receivedAt) }
    db.withTransaction { // the checkpoint only moves together with the mail it covers
        db.emails().insert(rows)
        db.emails().saveAccount(EmailAccountEntity(address, secret, f.uidValidity, f.lastUid, System.currentTimeMillis(), null))
    }
}

/** Signs in, reads recent mail and only then saves the account. Returns a problem to show, or null when connected. */
suspend fun connectGmail(ctx: Context, address: String, appPassword: String): String? = withContext(Dispatchers.IO) {
    val user = address.trim()
    if (!user.contains('@')) return@withContext "Enter your full Gmail address."
    val pw = cleanAppPassword(appPassword) ?: return@withContext "An app password is 16 letters. Don't use your normal Google password here."
    lock.withLock {
        try { store(ctx, user, Vault.encrypt(pw), fetchNew(user, pw, null, 0, System.currentTimeMillis())) }
        catch (e: CancellationException) { throw e }
        catch (e: javax.mail.MessagingException) { return@withLock explain(e, "Gmail did not accept this address and app password. Check both and try again.") }
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<GmailSyncWorker>(SYNC_HOURS, TimeUnit.HOURS).setInitialDelay(SYNC_HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()).build())
        null
    }
}

/** Reads mail that arrived since the last sync. The outcome is saved on the account row. False only when trying again soon could help. */
suspend fun syncGmail(ctx: Context): Boolean = withContext(Dispatchers.IO) {
    lock.withLock {
        val dao = AppDatabase.get(ctx).emails()
        val a = dao.account() ?: return@withLock true
        val pw = Vault.decrypt(a.secret) ?: run { dao.setError("This phone can no longer read the saved app password. Disconnect and connect again."); return@withLock true }
        try { store(ctx, a.address, a.secret, fetchNew(a.address, pw, a.uidValidity, a.lastUid, System.currentTimeMillis())); true }
        catch (e: CancellationException) { throw e }
        catch (e: javax.mail.MessagingException) { dao.setError(explain(e, "Gmail no longer accepts the saved app password. Disconnect and connect with a new one.")); e is AuthenticationFailedException }
    }
}

/** Removes the account, the app password, all stored mail headers and the key that encrypted them. */
suspend fun disconnectGmail(ctx: Context) = withContext(Dispatchers.IO) {
    WorkManager.getInstance(ctx).cancelUniqueWork(WORK)
    lock.withLock {
        val db = AppDatabase.get(ctx)
        db.withTransaction { db.emails().deleteAccount(); db.emails().deleteEmails() }
        Vault.forget()
    }
}

class GmailSyncWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = if (syncGmail(ctx) || runAttemptCount >= 2) Result.success() else Result.retry()
}
