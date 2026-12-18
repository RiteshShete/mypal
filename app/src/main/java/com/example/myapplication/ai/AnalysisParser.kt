package com.example.myapplication.ai

import org.json.JSONArray
import org.json.JSONObject

data class Analysis(val summary: String, val topics: List<String>, val keyPoints: List<String>)

/**
 * Validates untrusted model output. Returns null unless it is a JSON object with a non-empty summary.
 * Lists are clamped (<=4 topics, <=3 key points) and strings trimmed and length-capped, never trusted as-is.
 */
fun parseAnalysis(raw: String): Analysis? {
    val start = raw.indexOf('{'); val end = raw.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val obj = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull() ?: return null
    val summary = obj.optString("summary", "").trim().take(400).ifEmpty { return null }
    return Analysis(summary, strings(obj.optJSONArray("topics"), 4, 40), strings(obj.optJSONArray("key_points"), 3, 200))
}

private fun strings(a: JSONArray?, max: Int, len: Int): List<String> {
    if (a == null) return emptyList()
    return (0 until a.length()).mapNotNull { (a.opt(it) as? String)?.trim()?.take(len)?.takeIf { s -> s.isNotEmpty() } }.take(max)
}

fun toJsonArray(items: List<String>): String = JSONArray(items).toString()
fun fromJsonArray(json: String?): List<String> = runCatching { strings(JSONArray(json ?: "[]"), 10, 200) }.getOrDefault(emptyList())
