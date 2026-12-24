package com.example.myapplication.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** The one connected Gmail account and its sync checkpoint. No row = not connected. Every UID up to lastUid has been read; UIDs only mean something within one uidValidity. */
@Entity(tableName = "email_account")
data class EmailAccountEntity(
    @PrimaryKey val address: String,
    val secret: String, // app password, encrypted (see email/Vault.kt)
    val uidValidity: Long,
    val lastUid: Long,
    val lastSyncAt: Long,
    val lastError: String?, // shown to the user; null after a good sync
)

/** One email's header, never its body. sender and subject are encrypted. */
@Entity(tableName = "emails")
data class EmailEntity(
    @PrimaryKey val messageId: String, // the Message-ID header: survives a resync, and finds the original in Gmail
    val uid: Long,
    val sender: String,
    val subject: String,
    val receivedAt: Long,
)

@Dao
interface EmailDao {
    @Query("SELECT * FROM email_account LIMIT 1") fun observeAccount(): Flow<EmailAccountEntity?>
    @Query("SELECT * FROM email_account LIMIT 1") suspend fun account(): EmailAccountEntity?
    @Query("SELECT COUNT(*) FROM emails") fun observeCount(): Flow<Int>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveAccount(a: EmailAccountEntity)
    @Query("UPDATE email_account SET lastError = :error") suspend fun setError(error: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(emails: List<EmailEntity>)
    @Query("DELETE FROM email_account") suspend fun deleteAccount()
    @Query("DELETE FROM emails") suspend fun deleteEmails()
}
