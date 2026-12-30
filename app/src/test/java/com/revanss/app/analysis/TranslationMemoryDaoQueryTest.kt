package com.revanss.app.analysis

import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationMemoryDaoQueryTest {
    @Test
    fun rankedCandidateQueryFiltersApprovedRowsBeforeApplyingLimit() {
        val sql = TranslationMemoryDao.FIND_APPROVED_CANDIDATES_RANKED_QUERY
        val approvedFilter = sql.indexOf("status = 'APPROVED'", ignoreCase = true)
        val limitClause = sql.indexOf("LIMIT", ignoreCase = true)

        assertTrue("Ranked lookup must filter approved rows in SQL", approvedFilter >= 0)
        assertTrue("Approved filter must be applied before LIMIT", limitClause > approvedFilter)
    }
}
