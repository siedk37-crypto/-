package com.example.data.analytics

import com.example.data.model.MarsedReport
import com.example.data.model.SourceMode

enum class ArchiveFilterMode(val labelAr: String) {
    ALL("الكل"),
    PINNED("مثبّتة"),
    COMMENTS("تعليقات فعلية"),
    LINKS("روابط"),
    EXPLORATORY("استكشاف أولي"),
    ;

    fun matches(report: MarsedReport): Boolean = when (this) {
        ALL -> true
        PINNED -> report.pinned
        COMMENTS -> {
            val mode = report.sourceModeEnum()
            mode == SourceMode.YOUTUBE_COMMENTS || mode == SourceMode.USER_COMMENTS
        }
        LINKS -> report.sourceModeEnum() == SourceMode.URL_FETCHED
        EXPLORATORY -> report.sourceModeEnum() == SourceMode.EXPLORATORY_AI
    }
}

enum class ArchiveSortMode(val labelAr: String) {
    PINNED_THEN_NEWEST("المثبّتة ثم الأحدث"),
    HIGHEST_CONFIDENCE("الأعلى ثقة"),
    HIGHEST_DISSENT("الأعلى معارضة"),
    ;
}

object ArchiveQueryEngine {
    fun filterAndSort(
        reports: List<MarsedReport>,
        searchQuery: String,
        filterMode: ArchiveFilterMode,
        countryFilter: String? = null,
        sortMode: ArchiveSortMode = ArchiveSortMode.PINNED_THEN_NEWEST,
    ): List<MarsedReport> {
        val needle = searchQuery.trim()
        val filtered = reports.filter { report ->
            val matchesFilter = filterMode.matches(report)
            val matchesCountry = countryFilter.isNullOrBlank() ||
                report.countries.any { it.equals(countryFilter, ignoreCase = true) }
            val matchesSearch = needle.isEmpty() ||
                report.query.contains(needle, ignoreCase = true) ||
                report.summary.contains(needle, ignoreCase = true) ||
                report.expandedKeywords.any { it.contains(needle, ignoreCase = true) }
            matchesFilter && matchesCountry && matchesSearch
        }

        return when (sortMode) {
            ArchiveSortMode.PINNED_THEN_NEWEST -> filtered.sortedWith(
                compareByDescending<MarsedReport> { it.pinned }
                    .thenByDescending { it.createdAt?.seconds ?: Long.MIN_VALUE }
                    .thenByDescending { it.createdAt?.nanoseconds ?: 0 }
            )
            ArchiveSortMode.HIGHEST_CONFIDENCE -> filtered.sortedByDescending { it.confidenceScore }
            ArchiveSortMode.HIGHEST_DISSENT -> filtered.sortedByDescending { it.sentimentNegative }
        }
    }

    fun availableCountries(reports: List<MarsedReport>): List<String> =
        reports.flatMap { it.countries }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
}
