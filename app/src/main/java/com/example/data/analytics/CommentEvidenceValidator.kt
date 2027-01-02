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
            .distinct()
            .filter { quote ->
                val normalizedQuote = normalize(quote)
                normalizedQuote.isNotBlank() && normalizedSources.any { source ->
                    source.contains(normalizedQuote)
                }
            }
            .take(5)
            .toList()
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("\\s+"), " ").trim()
}
