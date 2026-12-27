package com.example.myapplication.recommendations

/** Display groups for the interest list. Order here is the order shown. "Other" is last and catches everything unmatched. */
val INTEREST_CATEGORIES = listOf("Design & UX", "AI & emerging tech", "Product & business", "Engineering", "Science & health", "Learning & productivity", "Other")

private val KEYWORDS = mapOf(
    "Design & UX" to listOf("design", "ux", "ui", "user experience", "interface", "figma", "typograph", "prototyp", "accessib", "brand", "illustrat", "visual", "creative", "animation", "motion"),
    "AI & emerging tech" to listOf("ai", "artificial", "machine learning", "llm", "deep learning", "neural", "generative", "gpt", "agent", "data science", "robot", "vr", "ar", "blockchain", "quantum", "emerging"),
    "Product & business" to listOf("product", "management", "strategy", "roadmap", "agile", "leadership", "startup", "business", "marketing", "sales", "finance", "career", "entrepreneur", "invest", "econom", "growth"),
    "Engineering" to listOf("software", "programming", "coding", "code", "developer", "engineer", "android", "kotlin", "web", "javascript", "python", "database", "sql", "cloud", "devops", "api", "security", "backend", "frontend"),
    "Science & health" to listOf("science", "health", "fitness", "nutrition", "medic", "psycholog", "biolog", "physics", "chemistry", "neuro", "sleep", "mental"),
    "Learning & productivity" to listOf("learning", "productiv", "habit", "study", "writing", "reading", "education", "memory", "focus", "note", "skill"),
)

// Short keywords (<= 3 letters, e.g. "ai", "ui") must be a whole word; longer ones match the start of a word ("design" finds "designing").
private val MATCHERS = KEYWORDS.mapValues { (_, kws) -> kws.map { k -> Regex(if (k.length <= 3) "\\b${Regex.escape(k)}\\b" else "\\b${Regex.escape(k)}", RegexOption.IGNORE_CASE) } }

/** Local, deterministic grouping: the first category with a keyword hit wins, in the order of [INTEREST_CATEGORIES]. */
fun categoryOf(topic: String): String = INTEREST_CATEGORIES.firstOrNull { c -> MATCHERS[c]?.any { it.containsMatchIn(topic) } == true } ?: "Other"
