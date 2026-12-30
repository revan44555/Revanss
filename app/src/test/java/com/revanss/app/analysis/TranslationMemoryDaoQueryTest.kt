package com.revanss.app.analysis

import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationMemoryDaoQueryTest {
    @Test
    fun rankedCandidateQueryFiltersMetadataBeforeLimit() {
        val sql = TranslationMemoryDao.FIND_APPROVED_CANDIDATES_RANKED_QUERY
        val limitClause = sql.indexOf("LIMIT", ignoreCase = true)
        listOf(
            "resourceKind = :resourceKind",
            "placeholderSignature = :placeholderSignature",
            "markupSignature = :markupSignature",
            "glossaryVersion = :glossaryVersion"
        ).forEach { filter ->
            val filterIndex = sql.indexOf(filter, ignoreCase = true)
            assertTrue("Missing SQL filter: $filter", filterIndex >= 0)
            assertTrue("Filter must be applied before LIMIT: $filter", filterIndex < limitClause)
        }
        assertTrue(sql.contains("glossaryVersion IS NULL", ignoreCase = true))
    }

    @Test
    fun rankedCandidateQueryFiltersApprovedRowsBeforeApplyingLimit() {
        val sql = TranslationMemoryDao.FIND_APPROVED_CANDIDATES_RANKED_QUERY
        val approvedFilter = sql.indexOf("status = 'APPROVED'", ignoreCase = true)
        val limitClause = sql.indexOf("LIMIT", ignoreCase = true)

        assertTrue("Ranked lookup must filter approved rows in SQL", approvedFilter >= 0)
        assertTrue("Approved filter must be applied before LIMIT", limitClause > approvedFilter)
    }
}
