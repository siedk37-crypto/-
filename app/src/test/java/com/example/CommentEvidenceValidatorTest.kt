package com.example

import com.example.data.analytics.CommentEvidenceValidator
import org.junit.Assert.assertEquals
import org.junit.Test

class CommentEvidenceValidatorTest {
    @Test
    fun filtersOutQuotesNotPresentInCollectedComments() {
        val result = CommentEvidenceValidator.filterVerifiedQuotes(
            candidates = listOf("ما اسم الفيلم؟", "الفيلم رائع جداً", "مثال نمطي: الفيلم"),
            sourceComments = listOf("لو سمحت ما اسم الفيلم؟")
        )
        assertEquals(listOf("ما اسم الفيلم؟"), result)
    }

    @Test
    fun countsOnlyCommentsContainingVerifiedQuotes() {
        assertEquals(
            2,
            CommentEvidenceValidator.countMatchingComments(
                verifiedQuotes = listOf("ما اسم الفيلم؟"),
                sourceComments = listOf("ما اسم الفيلم؟", "لو سمحت ما اسم الفيلم؟", "الفيلم رائع")
            )
        )
    }

    @Test
    fun returnsNoQuotesWhenThereAreNoSourceComments() {
        assertEquals(
            emptyList<String>(),
            CommentEvidenceValidator.filterVerifiedQuotes(listOf("مثال نمطي: سؤال"), emptyList())
        )
    }

    @Test
    fun normalizesArabicFormsWhitespaceAndPunctuation() {
        val result = CommentEvidenceValidator.filterVerifiedQuotes(
            candidates = listOf("أريد الفيلم؟"),
            sourceComments = listOf("اريد  الفيلم")
        )
        assertEquals(listOf("أريد الفيلم؟"), result)
    }

    @Test
    fun deduplicatesNormalizedQuotes() {
        val result = CommentEvidenceValidator.filterVerifiedQuotes(
            candidates = listOf("أريد الفيلم؟", "اريد الفيلم"),
            sourceComments = listOf("اريد الفيلم")
        )
        assertEquals(listOf("أريد الفيلم؟"), result)
    }
}
