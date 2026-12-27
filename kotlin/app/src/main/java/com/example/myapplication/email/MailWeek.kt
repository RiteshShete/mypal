package com.example.myapplication.email

import com.example.myapplication.events.isoDay
import com.example.myapplication.insights.Evidence
import com.example.myapplication.insights.Insight

/** The week's useful email: job news by company, and which dated items were dealt with. */
fun emailWeek(items: List<MailItem>, from: Long, to: Long): Insight {
    val came = items.filter { it.receivedAt in from until to }; val due = items.filter { it.due?.at?.let { d -> d in from until to } == true }
    val jobs = jobApplications(came).map { "${it.company}: ${it.status.label.lowercase()}" }
    val open = due.filter { !it.handled }
    val lines = jobs + listOfNotNull(
        due.takeIf { it.isNotEmpty() }?.let { "Dates from email this week: ${it.size}, of which ${it.size - open.size} dealt with." },
        came.filter { it.kind != MAIL_JOB }.takeIf { it.isNotEmpty() }?.let { "Other useful emails: ${it.size}." })
    val rows = (came + due).distinctBy { it.id }
    return Insight("email", "From your email", lines.ifEmpty { listOf("No useful email this week, or Gmail isn't connected.") }, rows.size, if (rows.size == 1) "email" else "emails", rows.isNotEmpty(),
        rows.sortedBy { it.receivedAt }.map { Evidence(isoDay(it.receivedAt), "${it.subject} · from ${senderName(it.sender)}" + if (it.handled) " · dealt with" else "") })
}
