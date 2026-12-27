package com.example.myapplication.events

import com.example.myapplication.ai.WordModel
import com.example.myapplication.ai.tokens

// Finds events in shared text whose wording the rules in Events.kt do not know, from labelled examples (resources/events/training.tsv, all invented).
// When a real item is sorted wrongly, add a similar invented one there and run EventSortTest, which scores the result.

private val I = RegexOption.IGNORE_CASE
private const val HINT_WEIGHT = 3

/** Words that go with one kind. Hints for the model, not rules: "talk" alone decides nothing. */
private val KIND_HINTS = listOf(
    "hackathon" to Regex("hackathon|hack ?day|hack(?:fest| night)|ideathon|datathon|buildathon|game ?jam|codefest|\\bctf\\b|build (?:day|weekend)|\\w+athon\\b(?<!marathon)", I),
    "webinar" to Regex("webinar|webcast|online session|live on (?:zoom|youtube|google meet)|(?:zoom|meet|teams) (?:link|par|pe|session|id)|live ?stream|\\bAMA\\b|online (?:talk|class|satsang)|live (?:q&a|session)", I),
    "workshop" to Regex("work ?shop|masterclass|hands-?on", I),
    "design_session" to Regex("design (?:session|jam|critique|crit|sprint)|ux (?:session|jam)|\\bcrit\\b|critique|sketch(?:ing)?[ -]?(?:walk|crawl|meet|night|with|along)?|portfolio (?:review|night)|(?:colou?r|type|photo) walk|life drawing|figure drawing|design ?-?a-?thon", I),
    "college_event" to Regex("inter-?(?:college|collegiate|school)|\\bfest\\b|campus|college|alumni|freshers|semester|\\bdept\\b|department|auditorium|\\biit\\b|\\bnit\\b|\\bnid\\b", I),
    "conference" to Regex("conference|summit|symposium|\\bexpo\\b|congress|design week|conclave|\\btedx|\\bforum\\b|\\bconf\\b|delegates?|\\w+conf\\b|keynotes?", I),
    "meetup" to Regex("meet-?\\s?up|community (?:event|gathering)|networking|mixer|potluck|get-?together|hangout|\\bmilte\\b|\\bmeet\\b|\\bclub\\b|\\bcircle\\b|coffee", I),
    "course" to Regex("\\bcourse\\b|boot ?camp|\\bcohort\\b|certification|\\bbatch\\b|\\bweeks?\\b.{0,40}(?:program|live|class)|classes|\\bintake\\b|enrol", I),
    "lecture" to Regex("lecture|\\btalks?\\b|seminar|panel|fireside|in conversation|colloquium|speaks? (?:on|about)|\\bprof\\b|\\bdr\\b", I),
    "other_event" to Regex("concert|exhibition|marathon|\\b\\d+ ?k\\b.{0,12}run|\\brun\\b|screening|contest|competition|quiz|open mic|stand-?up|\\bgig\\b|live in|\\btour\\b|\\bmela\\b|flea|market|festival|premiere|trek|tournament|\\bplay\\b|garba|show\\b|auction|drive\\b", I),
)

/** What an invitation has, and what articles, sales and job posts have. */
private val HINTS = listOf(
    "past" to Regex("recording|recorded|replay|recap|highlights|throwback|\\bwas\\b|last (?:week|month|year|night)|went to|attended|what (?:i|we) learn", I),
    "art" to Regex("how to|\\btips\\b|guide|tutorial|\\blessons?\\b|\\bbest\\b|\\btop \\d|\\d+ (?:ways|things|tips|lessons|mistakes)|review|explained|\\bvs\\.?\\b|why |what is|beginners|self-?paced|own pace|template|full (?:course|video)", I),
    "sale" to Regex("\\bsale\\b|\\boff\\b|discount|deal|coupon|emi\\b|buy|price drop|cashback|shipping|recharge", I),
    "job" to Regex("hiring|\\bjob\\b|vacanc|intern(?:ship)?s?\\b|\\bctc\\b|\\blpa\\b|resume|cv\\b|walk-?in interview", I),
    "vid" to Regex("youtube\\.com|youtu\\.be|spotify|netflix|medium\\.com|wikipedia|\\bepisode\\b|\\bpodcast\\b", I),
    "join" to Regex("\\bjoin\\b|come |doors? open|entry|passes|venue|seats?|slots?|limited|\\brsvp\\b|see you|free for all|bring|starts? at|going\\b|register|registration|invit|walk-?ins?|\\baa ?(?:jao|na|jana)\\b|aao", I),
    "host" to Regex("lu\\.ma|luma\\.com|eventbrite|meetup\\.com|unstop|devfolio|bookmyshow|insider\\.in|partiful|konfhub|townscript|allevents|district\\.in|hasgeek|zoom\\.us|meet\\.google|forms\\.gle|/events?/|/e/|airmeet|commudle|ti\\.to|/register|tickets?", I),
    "when" to Regex("\\b(?:today|tonight|tomorrow|tmrw|tom|kal|this|next|coming)?\\s*(?:mon|tues?|wed(?:nes)?|thu(?:rs)?|fri|sat(?:ur)?|sun)(?:day)?\\b|\\b(?:today|tonight|tomorrow|tmrw|kal|this weekend)\\b", I),
    "date" to Regex("\\b\\d{1,2}(?:st|nd|rd|th)?\\s*(?:-\\s*\\d+\\s*)?(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\b|\\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.? \\d{1,2}\\b|\\b\\d{1,2}/\\d{1,2}\\b|\\d{4}-\\d\\d-\\d\\d", I),
    "time" to Regex("\\b\\d{1,2}(?:[:.]\\d\\d)?\\s*[ap]\\.?m\\b|\\b\\d{1,2}:\\d\\d\\b|\\b\\d{1,2} ?baje", I),
    "price" to Regex("₹|\\brs\\.?\\b|\\bfree\\b", I),
    "place" to Regex("\\b(?:hall|auditorium|cafe|café|ground|park|studio|library|centre|center|hotel|brewery|beach|terrace|stadium|road|lawns?|garden|museum|gallery|venue|chowk|theatre)\\b|📍", I),
)
private val PRACTICAL = setOf("when", "date", "time", "join", "host", "place")

private fun features(text: String): Map<String, Int> = buildMap {
    val words = tokens(text); words.forEach { put(it, 1) }; words.zipWithNext { a, b -> put("$a $b", 1) }
    val title = text.lineSequence().first()
    for ((k, r) in KIND_HINTS) { if (r.containsMatchIn(text)) put("k:$k", HINT_WEIGHT); if (r.containsMatchIn(title)) put("t:$k", HINT_WEIGHT) }
    val found = HINTS.associate { (k, r) -> k to r.containsMatchIn(text) }
    found.forEach { (k, yes) -> put("h:$k $yes", HINT_WEIGHT) }
    put("h:${found.count { it.value && it.key in PRACTICAL }}", HINT_WEIGHT)
}

private val examples by lazy {
    WordModel::class.java.getResourceAsStream("/events/training.tsv")!!.bufferedReader().useLines { l -> l.map { it.split('\t') }.map { (kind, text) -> features(text.replace("\\n", "\n")) to kind }.toList() }
}
private const val NO = "none"
private val isEvent by lazy { WordModel(examples.map { (f, k) -> f to if (k == NO) NO else "event" }) }
private val kinds by lazy { WordModel(examples.filter { it.second != NO }) }

/** The kind of event a shared item announces, or null when it is something else. What the rules are sure of stands; the examples decide the rest. */
fun eventKindOf(corpus: String, refIso: String = isoDay(System.currentTimeMillis())): String? {
    detectEventKind(corpus, refIso)?.let { return it }
    val f = features(corpus)
    return if (isEvent.guess(f).first == NO) null else kinds.guess(f).first
}
