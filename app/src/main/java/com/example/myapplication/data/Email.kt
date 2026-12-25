package com.example.myapplication.data

import androidx.room.ColumnInfo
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

/** One useful email: its header and the date found in it, never its text. sender, subject, evidence (the sentence with the date), link, place, amount, status and company are encrypted. */
@Entity(tableName = "emails")
data class EmailEntity(
    @PrimaryKey val messageId: String, // the Message-ID header: survives a resync, and finds the original in Gmail
    val uid: Long,
    val sender: String,
    val subject: String,
    val receivedAt: Long,
    val kind: String, // MAIL_* in email/MailKinds.kt
    val dueAt: Long? = null, // local midnight when dueHasTime is false
    @ColumnInfo(defaultValue = "0") val dueHasTime: Boolean = false,
    val endAt: Long? = null,
    @ColumnInfo(defaultValue = "1") val sure: Boolean = true, // false: the user should check the date
    val evidence: String? = null,
    val link: String? = null, // video call
    @ColumnInfo(defaultValue = "0") val handled: Boolean = false, // the user dealt with it
    val place: String? = null,
    val amount: String? = null, // as Amount.toString writes it
    val status: String? = null, // a JobStatus the text gave, encrypted; null when only the subject says it
    val company: String? = null, // who a job email is about, encrypted, where the text was needed to tell
    @ColumnInfo(defaultValue = "0") val moved: Boolean = false, // the user chose the kind: later mail like it follows
)

/** What the user wrote to prepare for an interview, by lower-case company name. Their own words, so it stays when Gmail is disconnected. */
@Entity(tableName = "interview_notes")
data class InterviewNoteEntity(@PrimaryKey val company: String, val text: String, val updatedAt: Long)

@Dao
interface EmailDao {
    @Query("SELECT * FROM email_account LIMIT 1") fun observeAccount(): Flow<EmailAccountEntity?>
    @Query("SELECT * FROM email_account LIMIT 1") suspend fun account(): EmailAccountEntity?
    @Query("SELECT COUNT(*) FROM emails WHERE kind != 'none'") fun observeCount(): Flow<Int>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveAccount(a: EmailAccountEntity)
    @Query("UPDATE email_account SET lastError = :error") suspend fun setError(error: String)
    @Query("SELECT * FROM emails WHERE kind != 'none' ORDER BY receivedAt DESC") fun observeEmails(): Flow<List<EmailEntity>>
    @Query("SELECT * FROM emails WHERE moved = 1") suspend fun moved(): List<EmailEntity>
    @Query("UPDATE emails SET handled = 1 WHERE messageId IN (:ids)") suspend fun setHandled(ids: List<String>)
    @Query("UPDATE emails SET handled = 0 WHERE messageId IN (:ids)") suspend fun setOpen(ids: List<String>)
    @Query("UPDATE emails SET kind = :kind, moved = 1 WHERE messageId IN (:ids)") suspend fun setKind(ids: List<String>, kind: String)
    /** Only where [was] put it: anything else is the user's own choice. */
    @Query("UPDATE emails SET kind = :kind WHERE messageId = :id AND moved = 0 AND kind = :was") suspend fun refile(id: String, was: String, kind: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(emails: List<EmailEntity>)
    /** For mail stored before places, prices and job news were read from the text; an answered or moved email stays as the user left it. */
    @Query("UPDATE emails SET place = COALESCE(place, :place), amount = COALESCE(amount, :amount), status = COALESCE(status, :status), company = COALESCE(company, :company) WHERE messageId = :id") suspend fun addDetails(id: String, place: String?, amount: String?, status: String?, company: String?)
    @Query("SELECT text FROM interview_notes WHERE company = :company") suspend fun note(company: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveNote(n: InterviewNoteEntity)
    @Query("DELETE FROM email_account") suspend fun deleteAccount()
    @Query("DELETE FROM emails") suspend fun deleteEmails()
}
