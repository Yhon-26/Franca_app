package com.grafito.finanzas.data

import androidx.room.withTransaction
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.VoiceCommand
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class ReceiptSaveResult { SAVED, DUPLICATE, INVALID }
internal val receiptFingerprintFormat = Regex("[a-f0-9]{64}")

/** All related writes validate and commit against the database, never a stale UI snapshot. */
class FinanceRepository(private val database: FinanceDatabase) {
    private val dao = database.dao()
    private val mutex = Mutex()
    private val recentFavorites = mutableMapOf<Long, Long>()

    internal suspend fun confirmVoice(command: VoiceCommand): String? {
        when (command) {
            is VoiceCommand.Saving -> return changeGoal(command.goal, command.goal.copy(
                history = command.goal.history + Contribution(command.cents)))
            is VoiceCommand.Reminder -> {
                calendar(CalendarChange(null, command.event))
                return null
            }
            else -> Unit
        }
        return mutex.withLock {
            database.withTransaction {
                when (command) {
                    is VoiceCommand.Correction -> {
                        if (dao.latestExpense() != command.original)
                            return@withTransaction "El último gasto cambió. Vuelve a dictar la corrección."
                        require(command.cents in 1..Money.MAX_CENTS)
                        dao.updateTransaction(command.original.copy(amountCents = command.cents))
                    }
                    is VoiceCommand.PairOfExpenses -> {
                        val accounts = dao.allAccounts().map { it.id }
                        val categories = dao.allCategories().filter { it.type == EntryType.EXPENSE }.map { it.id }
                        val now = java.time.ZonedDateTime.now()
                        require(command.rows.size == 2)
                        for (row in command.rows) {
                            require(row.type == EntryType.EXPENSE && row.account in accounts &&
                                row.cents in 1..Money.MAX_CENTS && (row.category == null || row.category in categories))
                            dao.insertTransaction(TransactionEntity(type = EntryType.EXPENSE,
                                amountCents = row.cents, accountId = requireNotNull(row.account),
                                categoryId = row.category, note = row.concept.take(160),
                                occurredAt = row.day.atTime(now.toLocalTime()).atZone(now.zone).toInstant().toEpochMilli()))
                        }
                    }
                    else -> error("La consulta es de solo lectura")
                }
                null
            }
        }
    }

    suspend fun addAccount(name: String, opening: Long): Boolean = mutex.withLock {
        val clean = name.trim()
        if (clean.isEmpty() || clean.length > 40 || opening !in 0..Money.MAX_CENTS) return@withLock false
        database.withTransaction { dao.insertAccount(AccountEntity(name = clean, openingBalanceCents = opening)) }
        true
    }

    suspend fun setDefaultAccount(id: Long) = mutex.withLock {
        database.withTransaction {
            require(dao.allAccounts().any { it.id == id }) { "La cuenta ya no existe." }
            dao.setSettings(SettingsEntity(defaultAccountId = id))
        }
    }

    suspend fun setFavoriteAccount(favorite: FavoriteEntity, accountId: Long) = mutex.withLock {
        database.withTransaction {
            require(dao.allAccounts().any { it.id == accountId }) { "La cuenta ya no existe." }
            dao.favorite(favorite.id)?.let { dao.updateFavorite(it.copy(accountId = accountId)) }
        }
    }

    suspend fun addEntry(type: String, cents: Long, accountId: Long, categoryId: Long?, note: String,
                         existing: TransactionEntity? = null, favoriteTitle: String? = null,
                         sourceFavoriteId: Long? = null, occurredAt: Long? = null): TransactionEntity? = mutex.withLock {
        if (sourceFavoriteId != null && favoriteWasJustUsed(sourceFavoriteId)) return@withLock null
        database.withTransaction {
            if (type !in listOf(EntryType.EXPENSE, EntryType.INCOME) || cents !in 1..Money.MAX_CENTS ||
                dao.allAccounts().none { it.id == accountId }) return@withTransaction null
            if (sourceFavoriteId != null && dao.favorite(sourceFavoriteId) == null) return@withTransaction null
            val old = existing?.let { dao.transaction(it.id) ?: return@withTransaction null }
            if (old != existing || old?.type == EntryType.TRANSFER) return@withTransaction null
            val category = dao.allCategories().find { it.id == categoryId && it.type == type }
            val entry = TransactionEntity(id = old?.id ?: 0, type = type, amountCents = cents,
                accountId = accountId, categoryId = category?.id, note = note.trim().take(160),
                occurredAt = old?.occurredAt ?: occurredAt ?: System.currentTimeMillis(), receiptFingerprint = old?.receiptFingerprint,
                bcpOperationFingerprint = old?.bcpOperationFingerprint,
                recipientKey = old?.recipientKey?.takeIf { type == EntryType.EXPENSE })
            val saved = if (old == null) entry.copy(id = dao.insertTransaction(entry))
                        else entry.also { dao.updateTransaction(it) }
            if (old == null && type == EntryType.EXPENSE && favoriteTitle != null && sourceFavoriteId == null) {
                insertExpenseFavorite(favoriteTitle, cents, accountId, category?.id)
            }
            saved
        }?.also { if (sourceFavoriteId != null) recentFavorites[sourceFavoriteId] = System.nanoTime() }
    }

    suspend fun addFavorite(title: String, cents: Long, accountId: Long, categoryId: Long?): Boolean = mutex.withLock {
        database.withTransaction {
            if (cents !in 1..Money.MAX_CENTS || dao.allAccounts().none { it.id == accountId }) return@withTransaction false
            val category = dao.allCategories().find { it.id == categoryId && it.type == EntryType.EXPENSE }
            if (categoryId != null && category == null) return@withTransaction false
            insertExpenseFavorite(title, cents, accountId, category?.id)
            true
        }
    }

    private suspend fun insertExpenseFavorite(title: String, cents: Long, accountId: Long, categoryId: Long?) {
        dao.insertFavorite(FavoriteEntity(title = title.trim().take(35).ifBlank { "Gasto frecuente" },
            amountCents = cents, categoryId = categoryId, accountId = accountId))
    }

    internal suspend fun isDuplicateSharedReceipt(fingerprint: String, operationFingerprint: String?): Boolean =
        database.withTransaction {
            if (operationFingerprint == null) return@withTransaction dao.hasReceipt(fingerprint)
            if (dao.hasReceipt(operationFingerprint)) return@withTransaction true
            // Re-sharing the same file can add the operation ID that older versions did not store.
            val linked = dao.attachBcpOperation(fingerprint, operationFingerprint) > 0
            if (linked) database.bcpMailSuggestions().dismiss(operationFingerprint)
            linked || dao.hasReceipt(fingerprint)
        }

    internal suspend fun saveSharedExpense(
        fingerprint: String, operation: String, cents: Long, accountName: String, occurredAt: Long,
        recipientKey: String? = null, merchantName: String? = null
    ): ReceiptSaveResult = mutex.withLock {
        database.withTransaction {
            if (dao.hasReceipt(fingerprint, operation)) return@withTransaction ReceiptSaveResult.DUPLICATE
            val matching = dao.allAccounts().filter { it.name.trim().equals(accountName, ignoreCase = true) }
            if (matching.size > 1) return@withTransaction ReceiptSaveResult.INVALID
            val account = matching.firstOrNull()?.id ?: dao.insertAccount(AccountEntity(name = accountName))
            insertReceipt(fingerprint, cents, account, null, merchantName ?: "Pago con $accountName", null,
                occurredAt = occurredAt, operationFingerprint = operation, recipientKey = recipientKey)
        }
    }

    internal suspend fun saveBcpReceipt(fingerprint: String, cents: Long, accountId: Long, destinationId: Long?,
                                        note: String, categoryId: Long? = null,
                                        occurredAt: Long = System.currentTimeMillis(),
                                        operationFingerprint: String? = null,
                                        recipientKey: String? = null): ReceiptSaveResult = mutex.withLock {
        insertReceipt(fingerprint, cents, accountId, destinationId, note, categoryId, occurredAt, operationFingerprint, recipientKey)
    }

    private suspend fun insertReceipt(fingerprint: String, cents: Long, accountId: Long, destinationId: Long?,
                                      note: String, categoryId: Long?, occurredAt: Long,
                                      operationFingerprint: String?, recipientKey: String?): ReceiptSaveResult =
        database.withTransaction {
            val accounts = dao.allAccounts()
            if (!receiptFingerprintFormat.matches(fingerprint) || cents !in 1..Money.MAX_CENTS ||
                (operationFingerprint != null && (!receiptFingerprintFormat.matches(operationFingerprint) || operationFingerprint == fingerprint)) ||
                accounts.none { it.id == accountId } || destinationId == accountId ||
                (destinationId != null && accounts.none { it.id == destinationId })) {
                return@withTransaction ReceiptSaveResult.INVALID
            }
            if (categoryId != null && (destinationId != null ||
                    dao.allCategories().none { it.id == categoryId && it.type == EntryType.EXPENSE })) {
                return@withTransaction ReceiptSaveResult.INVALID
            }
            if (dao.hasReceipt(fingerprint, operationFingerprint)) return@withTransaction ReceiptSaveResult.DUPLICATE
            dao.insertTransaction(TransactionEntity(
                type = if (destinationId == null) EntryType.EXPENSE else EntryType.TRANSFER,
                amountCents = cents,
                accountId = accountId,
                toAccountId = destinationId,
                categoryId = categoryId,
                note = note.trim().take(160).ifBlank { if (destinationId == null) "Pago BCP" else "Transferencia BCP" },
                occurredAt = occurredAt,
                receiptFingerprint = fingerprint,
                bcpOperationFingerprint = operationFingerprint,
                recipientKey = recipientKey?.takeIf { destinationId == null }
            ))
            operationFingerprint?.let { database.bcpMailSuggestions().dismiss(it) }
            ReceiptSaveResult.SAVED
        }

    suspend fun transfer(cents: Long, from: Long, to: Long, note: String, occurredAt: Long? = null): TransactionEntity? = mutex.withLock {
        database.withTransaction {
            val accounts = dao.allAccounts()
            if (cents !in 1..Money.MAX_CENTS || from == to || accounts.none { it.id == from } ||
                accounts.none { it.id == to }) return@withTransaction null
            val entry = TransactionEntity(type = EntryType.TRANSFER, amountCents = cents,
                accountId = from, toAccountId = to, note = note.trim().take(160),
                occurredAt = occurredAt ?: System.currentTimeMillis())
            entry.copy(id = dao.insertTransaction(entry))
        }
    }

    private fun favoriteWasJustUsed(id: Long): Boolean =
        recentFavorites[id]?.let { System.nanoTime() - it < 1_500_000_000L } ?: false

    suspend fun deleteEntry(entry: TransactionEntity) = mutex.withLock {
        database.withTransaction {
            require(dao.transaction(entry.id) == entry) { "El movimiento cambió. Vuelve a abrirlo." }
            dao.deleteTransaction(entry)
        }
    }
    suspend fun restoreEntry(entry: TransactionEntity) = mutex.withLock { dao.restoreTransaction(entry) }
    suspend fun removeFavorite(favorite: FavoriteEntity) = mutex.withLock { dao.deleteFavorite(favorite) }
    suspend fun deleteAccount(account: AccountEntity): Boolean = mutex.withLock {
        database.withTransaction {
            if (dao.accountsCount() <= 1 || dao.countAccountTransactions(account.id) > 0) return@withTransaction false
            if (dao.allGoals().any { it.accountId == account.id } || dao.allEvents().any { it.account == account.id }) return@withTransaction false
            dao.deleteAccount(account)
            true
        }
    }

    suspend fun setMonthlyBudget(month: java.time.YearMonth, cents: Long?) = mutex.withLock {
        if (cents == null) dao.deleteBudget(month.toString())
        else {
            require(cents in 1..Money.MAX_CENTS)
            dao.setBudget(MonthlyBudgetEntity(month.toString(), cents))
        }
    }

    suspend fun changeGoal(before: Goal?, after: Goal?): String? = mutex.withLock {
        database.withTransaction {
            val goals = dao.allGoals()
            val current = goals.find { it.id == (before ?: after)?.id }
            if (current != before) return@withTransaction "La meta cambió. Vuelve a abrirla."
            if (after == null) {
                dao.allEvents().filter { it.goalId == before?.id && it.goalId != null }.forEach { dao.deleteEvent(it) }
                dao.deleteGoal(requireNotNull(before))
                return@withTransaction null
            }
            require(before == null || before.id == after.id)
            if (before == null && goals.size >= 1000) return@withTransaction "Alcanzaste el límite de metas."
            if (runCatching { after.validate() }.isFailure)
                return@withTransaction "Revisa el objetivo y el saldo de cada aporte."
            val previous = before?.takeIf { it.accountId == after.accountId }?.reserved ?: 0L
            if (after.reserved > previous) {
                val balance = com.grafito.finanzas.model.FinanceMath.accountBalances(
                    dao.allAccounts(), dao.allTransactions()
                ).getValue(after.accountId)
                val other = goals.filter { it.accountId == after.accountId && it.id != after.id }.sumOf { it.reserved }
                if (after.reserved > balance - other) return@withTransaction "Saldo disponible insuficiente en esta cuenta."
            }
            if (before != null && (before.accountId != after.accountId || after.archived)) {
                dao.allEvents().filter { it.goalId == after.id }.forEach {
                    dao.saveEvent(it.copy(account = after.accountId, cancelled = it.cancelled || after.archived))
                }
            }
            dao.saveGoal(after)
            null
        }
    }

    suspend fun changeDebt(before: Debt?, after: Debt?): Boolean = mutex.withLock {
        database.withTransaction {
            val id = (before ?: after)?.id ?: return@withTransaction false
            val debts = dao.allDebts()
            if (debts.find { it.id == id } != before) return@withTransaction false
            if (after == null) dao.deleteDebt(requireNotNull(before)) else {
                if (after.id != id || before == null && debts.size >= 10000) return@withTransaction false
                after.validate()
                dao.saveDebt(after)
            }
            true
        }
    }

    suspend fun calendar(change: CalendarChange) = mutex.withLock {
        database.withTransaction { dao.applyCalendar(change) }
    }

    suspend fun snapshot(): BackupSnapshot = mutex.withLock {
        database.withTransaction { BackupSnapshot(dao.allAccounts(), dao.allCategories(), dao.allTransactions(),
            dao.allFavorites(), dao.currentSettings()?.defaultAccountId, budgets = dao.allBudgets(), goals = dao.allGoals(), events = dao.allEvents(), debts = dao.allDebts()) }
    }

    suspend fun restore(snapshot: BackupSnapshot) = mutex.withLock {
        snapshot.validate()
        database.withTransaction {
            database.yapeSuggestions().dismissAll()
            database.bcpMailSuggestions().dismissAll()
            dao.clearEvents()
            dao.clearDebts()
            snapshot.debts.forEach { dao.saveDebt(it) }
            dao.clearGoals()
            dao.clearBudgets()
            dao.clearTransactions(); dao.clearFavorites(); dao.clearSettings(); dao.clearCategories(); dao.clearAccounts()
            snapshot.accounts.forEach { dao.insertAccount(it) }
            snapshot.categories.forEach { dao.insertCategory(it) }
            snapshot.transactions.forEach { dao.insertTransaction(it) }
            snapshot.favorites.forEach { dao.insertFavorite(it) }
            dao.setSettings(SettingsEntity(defaultAccountId = snapshot.defaultAccountId))
            snapshot.events.forEach { dao.saveEvent(it) }
            snapshot.goals.forEach { dao.saveGoal(it) }
            snapshot.budgets.forEach { dao.setBudget(it) }
            dao.ensureCategoryCatalog()
        }
        recentFavorites.clear()
    }
}
