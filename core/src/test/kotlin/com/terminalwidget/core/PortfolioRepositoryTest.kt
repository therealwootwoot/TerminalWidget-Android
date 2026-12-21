package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals

class PortfolioRepositoryTest {
    private val saved = PortfolioSnapshot(emptyList(), listOf(Position("SAP.DE", 1.0, 100.0, "EUR")), emptyList())
    private val base = RemotePortfolio("1", saved)
    private val local = saved.copy(positions = listOf(saved.positions.single().copy(shares = 2.0)))
    private val remote = RemotePortfolio("2", saved.copy(positions = emptyList()))

    @Test fun oneSidedChangesAreProposals() {
        assertEquals(SyncDecision.UNCHANGED, syncDecision(base, saved, base))
        assertEquals(SyncDecision.OFFER_UPLOAD, syncDecision(base, local, base))
        assertEquals(SyncDecision.OFFER_DOWNLOAD, syncDecision(base, saved, remote))
    }

    @Test fun neverGuessOnMissingRemoteOrDivergence() {
        assertEquals(SyncDecision.REVIEW, syncDecision(base, saved, null))
        assertEquals(SyncDecision.REVIEW, syncDecision(base, local, remote))
        assertEquals(SyncDecision.REVIEW, syncDecision(null, local, remote))
    }
}
