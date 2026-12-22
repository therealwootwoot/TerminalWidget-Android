package com.terminalwidget.core

/** Keep related financial records together. Device credentials and derived caches stay local. */
data class PortfolioSnapshot(
    val transactions: List<Transaction>,
    val positions: List<Position>,
    val plans: List<SavingsPlan>,
)

fun interface PortfolioRepository {
    fun snapshot(): PortfolioSnapshot
}

/** A null revision means the remote portfolio has never existed. Revisions are opaque. */
data class RemotePortfolio(val revision: String, val data: PortfolioSnapshot) {
    init { require(revision.isNotBlank()) }
}

sealed interface PushResult {
    data class Accepted(val saved: RemotePortfolio) : PushResult
    data class Conflict(val current: RemotePortfolio?) : PushResult
}

/** Bound to one authenticated account. Transport failures must throw, never simulate an empty account. */
interface PortfolioSync {
    suspend fun pull(): RemotePortfolio?

    /** Compare and write atomically. A retry of the same operation must be idempotent. */
    suspend fun push(data: PortfolioSnapshot, expectedRevision: String?, operationId: String): PushResult
}

enum class SyncDecision { UNCHANGED, OFFER_UPLOAD, OFFER_DOWNLOAD, REVIEW }

/** A missing remote or divergent changes never authorize deletion or automatic replacement. */
fun syncDecision(base: RemotePortfolio?, local: PortfolioSnapshot, remote: RemotePortfolio?): SyncDecision = when {
    local == remote?.data -> SyncDecision.UNCHANGED
    remote == null && base != null -> SyncDecision.REVIEW
    remote == base -> SyncDecision.OFFER_UPLOAD
    base?.data == local -> SyncDecision.OFFER_DOWNLOAD
    else -> SyncDecision.REVIEW
}
