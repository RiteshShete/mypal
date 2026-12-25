package com.example.myapplication.ai

import kotlin.math.exp
import kotlin.math.ln

private const val SMOOTH = 0.1
private val TOKEN = Regex("\\p{L}+(?:'[a-z]+)?|\\d+|[₹$%?!]")
internal fun tokens(s: String) = TOKEN.findAll(s.lowercase().replace('’', '\'')).map { if (it.value[0].isDigit()) "#" else it.value }.toList()

/** Naive Bayes: how often each word goes with each label. Small enough to learn at start, in well under a second. */
internal class WordModel(examples: List<Pair<Map<String, Int>, String>>) {
    private val known = examples.flatMapTo(HashSet()) { it.first.keys }
    private val labels = examples.groupBy({ it.second }, { it.first }).mapValues { (_, docs) ->
        val n = HashMap<String, Int>(); docs.forEach { d -> d.keys.forEach { n.merge(it, 1, Int::plus) } }
        Triple(ln(docs.size.toDouble() / examples.size), n, n.values.sum() + SMOOTH * known.size)
    }
    /** The likeliest label and how likely it is. */
    fun guess(f: Map<String, Int>, not: String? = null): Pair<String, Double> {
        val seen = f.filterKeys { it in known }
        val score = labels.filterKeys { it != not }.mapValues { (_, l) -> l.first + seen.entries.sumOf { (w, times) -> times * ln(((l.second[w] ?: 0) + SMOOTH) / l.third) } }
        val best = score.maxByOrNull { it.value }!!
        return best.key to 1 / score.values.sumOf { exp(it - best.value) }
    }
}
