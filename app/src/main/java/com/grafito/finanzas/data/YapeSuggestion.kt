package com.grafito.finanzas.data

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Ignore
import kotlinx.coroutines.flow.map
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "yape_suggestions")
data class YapeSuggestion @Ignore constructor(
    @PrimaryKey val id: String,
    val amountCents: Long,
    val receivedAt: Long,
    val pending: Boolean = true,
    @ColumnInfo(defaultValue = "0") val outgoing: Boolean = false,
    val partyKey: String? = null,
    @ColumnInfo(defaultValue = "0") val ownTransfer: Boolean = false,
    val recipientKey: String? = null,
    val merchantName: String? = null,
    @Ignore val counterpart: YapeSuggestion? = null,
    @Ignore val fromYape: Boolean = false
) {
    constructor(id: String, amountCents: Long, receivedAt: Long, pending: Boolean, outgoing: Boolean,
                partyKey: String?, ownTransfer: Boolean, recipientKey: String?, merchantName: String?) :
        this(id, amountCents, receivedAt, pending, outgoing, partyKey, ownTransfer, recipientKey, merchantName, null, false)

    val suggestedTransfer: Boolean get() = counterpart != null || fromYape
    val route: String get() = if (outgoing) "Plin → Yape" else "Yape → Plin"
    val displayLabel: String get() = if (suggestedTransfer) route else merchantName?.let { "$provider · $it" } ?: label

    // Legacy Yape events use bare hashes. Namespace Plin events in the same inbox.
    val provider: String get() = if (id.startsWith(PLIN_PREFIX)) "Plin" else "Yape"
    val label: String get() = if (outgoing) "$provider enviado" else "$provider recibido"

    companion object {
        const val PLIN_PREFIX = "plin-"
    }
}

internal data class YapeConfirmation(val suggestion: YapeSuggestion, val transaction: TransactionEntity, val counterpart: YapeSuggestion? = null)

@Dao
interface YapeSuggestionDao {
    @Query("SELECT * FROM yape_suggestions WHERE pending = 1 ORDER BY receivedAt DESC LIMIT 20")
    fun pending(): Flow<List<YapeSuggestion>>

    @Query("SELECT * FROM yape_suggestions WHERE id = :id AND pending = 1")
    suspend fun findPending(id: String): YapeSuggestion?

    @Query("SELECT * FROM yape_suggestions WHERE pending = 1 OR ownTransfer = 1 ORDER BY receivedAt DESC, id")
    fun observedPayments(): Flow<List<YapeSuggestion>>

    @Query("SELECT * FROM yape_suggestions WHERE pending = 1 OR ownTransfer = 1 ORDER BY receivedAt DESC, id")
    suspend fun payments(): List<YapeSuggestion>

    @Query("SELECT COUNT(*) FROM yape_suggestions WHERE id IN (:ids) AND pending = 0 AND amountCents = 0")
    suspend fun closedCount(ids: List<String>): Int

    @Query("UPDATE yape_suggestions SET partyKey = :key WHERE id = :id AND pending = 1 AND partyKey IS NULL")
    suspend fun identify(id: String, key: String): Int

    @Query("UPDATE yape_suggestions SET ownTransfer = 1, partyKey = :key WHERE id = :id")
    suspend fun rememberTransfer(id: String, key: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(suggestion: YapeSuggestion): Long

    @Query("UPDATE yape_suggestions SET pending = 0, amountCents = 0, merchantName = NULL, recipientKey = NULL, partyKey = NULL WHERE id = :id AND pending = 1")
    suspend fun dismiss(id: String): Int

    @Query("""
        UPDATE yape_suggestions SET pending = 1, ownTransfer = 0, amountCents = :amountCents,
            partyKey = :party, recipientKey = :recipient, merchantName = :merchant
        WHERE id = :id AND pending = 0 AND amountCents = 0 AND receivedAt = :receivedAt AND outgoing = :outgoing
    """)
    suspend fun reopen(id: String, amountCents: Long, receivedAt: Long, outgoing: Boolean,
                       party: String?, recipient: String?, merchant: String?): Int

    @Query("UPDATE yape_suggestions SET pending = 0, amountCents = 0, ownTransfer = 0, partyKey = NULL, recipientKey = NULL, merchantName = NULL")
    suspend fun dismissAll()

    @Query("""UPDATE yape_suggestions SET merchantName = NULL, recipientKey = NULL,
        partyKey = CASE WHEN ownTransfer = 1 THEN partyKey ELSE NULL END
        WHERE pending = 0 AND (merchantName IS NOT NULL OR recipientKey IS NOT NULL OR (ownTransfer = 0 AND partyKey IS NOT NULL))""")
    suspend fun minimizeClosed()

    @Query("DELETE FROM yape_suggestions WHERE receivedAt < :cutoff")
    suspend fun prune(cutoff: Long)
}

internal interface YapeReviewRepository {
    val pending: Flow<List<YapeSuggestion>>
    suspend fun findPending(id: String): YapeSuggestion?
    suspend fun expireOld()
    suspend fun discard(id: String): Int
    suspend fun confirmForReview(id: String, yapeAccountId: Long, amountCents: Long,
                                 categoryId: Long?, otherAccountId: Long?, partnerId: String? = null, concept: String? = null): YapeConfirmation?
    suspend fun undoConfirmation(confirmation: YapeConfirmation): Boolean
}

internal class YapeInbox(private val database: FinanceDatabase) : YapeReviewRepository {
    private val suggestions = database.yapeSuggestions()
    override val pending = suggestions.observedPayments().map { OwnTransfers.group(it).take(20) }
    override suspend fun findPending(id: String) = grouped().firstOrNull { it.id == id || it.counterpart?.id == id }

    suspend fun suggestedCategory(notice: YapeSuggestion): CategoryEntity? =
        if (notice.outgoing && !notice.suggestedTransfer) database.dao().recipientSuggestion(notice.recipientKey) else null

    internal suspend fun quickAccount(notice: YapeSuggestion): Long? {
        if (notice.provider != "Plin" || !notice.outgoing || notice.suggestedTransfer) return null
        return com.grafito.finanzas.model.VoiceCategory.account(notice.provider, database.dao().allAccounts())?.id
    }

    internal suspend fun confirmSuggested(id: String, cents: Long, receivedAt: Long, account: Long,
                                          category: Long, name: String): YapeConfirmation? = database.withTransaction {
        val current = findPending(id)?.takeIf { it.id == id && it.amountCents == cents && it.receivedAt == receivedAt }
            ?: return@withTransaction null
        if (quickAccount(current) != account) return@withTransaction null
        val learned = suggestedCategory(current) ?: return@withTransaction null
        if (learned.id != category || learned.name != name) return@withTransaction null
        confirmForReview(id, account, cents, category, otherAccountId = null)
    }

    suspend fun grouped() = OwnTransfers.group(suggestions.payments())

    suspend fun record(suggestion: YapeSuggestion): Boolean = database.withTransaction {
        val cutoff = System.currentTimeMillis() - RETENTION_MILLIS
        suggestions.prune(cutoff)
        if (suggestion.receivedAt < cutoff || (suggestion.outgoing &&
                database.dao().hasReceipt(suggestion.id.removePrefix(YapeSuggestion.PLIN_PREFIX)))) return@withTransaction false
        val inserted = suggestions.insert(suggestion) != -1L
        // Upgrade pending notices created before the transfer matcher was installed.
        inserted || (suggestion.partyKey != null && suggestions.identify(suggestion.id, suggestion.partyKey) == 1)
    }

    override suspend fun discard(id: String) = suggestions.dismiss(id)

    override suspend fun expireOld() = suggestions.prune(System.currentTimeMillis() - RETENTION_MILLIS)

    suspend fun confirm(id: String, yapeAccountId: Long, amountCents: Long, categoryId: Long? = null,
                        otherAccountId: Long? = null): Boolean =
        confirmForReview(id, yapeAccountId, amountCents, categoryId, otherAccountId) != null

    override suspend fun confirmForReview(id: String, yapeAccountId: Long, amountCents: Long, categoryId: Long?,
                                         otherAccountId: Long?, partnerId: String?, concept: String?): YapeConfirmation? = database.withTransaction {
        if (amountCents !in 1..com.grafito.finanzas.model.Money.MAX_CENTS) return@withTransaction null
        val candidate = findPending(id)?.takeIf { it.id == id } ?: return@withTransaction null
        val partner = candidate.counterpart.takeIf { otherAccountId != null }
        if (partner?.id != partnerId || (partner != null && amountCents != candidate.amountCents)) {
            return@withTransaction null
        }
        val dao = database.dao()
        val accounts = dao.allAccounts()
        if (accounts.none { it.id == yapeAccountId }) return@withTransaction null
        if (otherAccountId != null && (otherAccountId == yapeAccountId || accounts.none { it.id == otherAccountId })) {
            return@withTransaction null
        }
        val type = when {
            otherAccountId != null -> EntryType.TRANSFER
            candidate.outgoing -> EntryType.EXPENSE
            else -> EntryType.INCOME
        }
        if (categoryId != null && (type == EntryType.TRANSFER ||
                dao.allCategories().none { it.id == categoryId && it.type == type })) {
            return@withTransaction null
        }
        if (suggestions.dismiss(id) != 1) return@withTransaction null
        if (partner != null) check(suggestions.dismiss(partner.id) == 1)
        val ownRoute = type == EntryType.TRANSFER && candidate.provider == "Plin" &&
            accounts.any { it.id == otherAccountId && it.name.trim().equals("Yape", ignoreCase = true) }
        if (ownRoute && candidate.partyKey != null) suggestions.rememberTransfer(id, candidate.partyKey)
        val entry = TransactionEntity(
            type = type,
            amountCents = amountCents,
            accountId = if (candidate.outgoing) yapeAccountId else otherAccountId ?: yapeAccountId,
            toAccountId = otherAccountId?.let { if (candidate.outgoing) it else yapeAccountId },
            categoryId = categoryId,
            note = when (type) {
                EntryType.INCOME, EntryType.EXPENSE -> concept?.trim()?.takeIf { it.length in 1..160 } ?: candidate.merchantName ?: candidate.label
                else -> if (ownRoute) candidate.route
                    else if (candidate.outgoing) "Transferencia desde ${candidate.provider}" else "Transferencia a ${candidate.provider}"
            },
            occurredAt = candidate.receivedAt,
            recipientKey = candidate.recipientKey.takeIf { type == EntryType.EXPENSE },
            receiptFingerprint = id.removePrefix(YapeSuggestion.PLIN_PREFIX).takeIf { candidate.outgoing }
        )
        YapeConfirmation(candidate, entry.copy(id = dao.insertTransaction(entry)), partner)
    }

    override suspend fun undoConfirmation(confirmation: YapeConfirmation): Boolean = database.withTransaction {
        val entry = confirmation.transaction
        val original = confirmation.suggestion
        val dao = database.dao()
        if (dao.transaction(entry.id) != entry) return@withTransaction false
        val notices = listOfNotNull(original, confirmation.counterpart)
        if (suggestions.closedCount(notices.map { it.id }) != notices.size) return@withTransaction false
        for (notice in notices) {
            check(suggestions.reopen(notice.id, notice.amountCents, notice.receivedAt, notice.outgoing,
                notice.partyKey, notice.recipientKey, notice.merchantName) == 1)
        }
        dao.deleteTransaction(entry)
        true
    }

    internal companion object {
        const val RETENTION_MILLIS = 7 * 24 * 60 * 60 * 1000L
    }
}
