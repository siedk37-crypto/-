package com.example.data.analytics

/**
 * Keeps only candidate evidence quotes that can be found in at least one collected source comment.
 * This is a provenance check, not a semantic verification of the model's interpretation.
 */
object CommentEvidenceValidator {
    fun filterVerifiedQuotes(candidates: List<String>, sourceComments: List<String>): List<String> {
        if (sourceComments.isEmpty()) return emptyList()
        val normalizedSources = sourceComments.map(::normalize).filter { it.isNotBlank() }
        return candidates.asSequence()
            .map { it.trim() }
            .filter { it.length >= 4 }
            .distinctBy(::normalize)
            .filter { quote ->
                val normalizedQuote = normalize(quote)
                normalizedQuote.length >= 4 && normalizedSources.any { source ->
                    source.contains(normalizedQuote)
                }
            }
            .take(5)
            .toList()
    }

    fun countMatchingComments(verifiedQuotes: List<String>, sourceComments: List<String>): Int {
        if (verifiedQuotes.isEmpty() || sourceComments.isEmpty()) return 0
        val normalizedQuotes = verifiedQuotes.map(::normalize)
            .filter { it.length >= 4 }
            .distinct()
        return sourceComments.count { comment ->
            val normalizedComment = normalize(comment)
            normalizedQuotes.any { quote -> normalizedComment.contains(quote) }
        }
    }

    private fun normalize(value: String): String =
        value.lowercase()
            .replace(Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u200B-\\u200D\\uFEFF]"), "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
            .replace('ة', 'ه')
            .replace(Regex("[\\p{P}\\p{S}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
