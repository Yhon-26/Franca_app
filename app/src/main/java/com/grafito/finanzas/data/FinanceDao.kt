package com.grafito.finanzas.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

data class AccountBalance(val id: Long, val balance: Long)
data class CategoryCount(val categoryId: Long, val count: Int)

private const val BALANCES = """
    SELECT id, openingBalanceCents +
    COALESCE((SELECT SUM(CASE type WHEN 'INCOME' THEN amountCents
        WHEN 'EXPENSE' THEN -amountCents WHEN 'TRANSFER' THEN -amountCents ELSE 0 END)
        FROM transactions WHERE accountId = accounts.id), 0) +
    COALESCE((SELECT SUM(amountCents) FROM transactions
        WHERE toAccountId = accounts.id AND accountId != accounts.id AND type = 'TRANSFER'), 0)
    AS balance FROM accounts
"""

@Dao
interface FinanceDao {
    @Query("SELECT * FROM debts ORDER BY created DESC, id") fun debts(): Flow<List<Debt>>
    @Query("SELECT * FROM debts ORDER BY created DESC, id") suspend fun allDebts(): List<Debt>
    @Upsert suspend fun saveDebt(debt: Debt)
    @Delete suspend fun deleteDebt(debt: Debt)
    @Query("DELETE FROM debts") suspend fun clearDebts()

    @Query("SELECT * FROM calendar_events ORDER BY id") fun events(): Flow<List<CalendarEvent>>
    @Query("SELECT * FROM calendar_events ORDER BY id") suspend fun allEvents(): List<CalendarEvent>
    @Upsert suspend fun saveEvent(event: CalendarEvent)
    @Delete suspend fun deleteEvent(event: CalendarEvent)
    @Query("DELETE FROM calendar_events") suspend fun clearEvents()

    @Query("SELECT * FROM savings ORDER BY archived, priority DESC, rowid")
    fun goals(): Flow<List<Goal>>
    @Query("SELECT * FROM savings ORDER BY archived, priority DESC, rowid")
    suspend fun allGoals(): List<Goal>
    @Upsert suspend fun saveGoal(goal: Goal)
    @Delete suspend fun deleteGoal(goal: Goal)
    @Query("DELETE FROM savings") suspend fun clearGoals()

    @Query("SELECT * FROM accounts ORDER BY id")
    fun accounts(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM categories ORDER BY id")
    fun categories(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM transactions ORDER BY occurredAt DESC, id DESC")
    fun transactions(): Flow<List<TransactionEntity>>
    @Query("SELECT * FROM favorites ORDER BY id DESC")
    fun favorites(): Flow<List<FavoriteEntity>>
    @Query("SELECT * FROM settings WHERE id = 1")
    fun settings(): Flow<SettingsEntity?>

    @Query("""SELECT categoryId, amountCents, occurredAt, note FROM transactions
        WHERE type = 'EXPENSE' AND occurredAt >= :start AND occurredAt < :end""")
    fun budgetExpenses(start: Long, end: Long): Flow<List<com.grafito.finanzas.model.BudgetExpense>>

    @Query("""SELECT COALESCE(SUM(CASE type WHEN 'EXPENSE' THEN -amountCents
        WHEN 'INCOME' THEN amountCents ELSE 0 END), 0) FROM transactions WHERE occurredAt < :start""")
    suspend fun netBefore(start: Long): Long

    @Query("SELECT * FROM transactions WHERE occurredAt >= :start AND occurredAt <= :through ORDER BY id")
    suspend fun dailyEntries(start: Long, through: Long): List<TransactionEntity>

    @Query("SELECT amountCents FROM monthly_budgets WHERE month = :month")
    fun monthlyBudget(month: String): Flow<Long?>
    @Query("SELECT * FROM monthly_budgets ORDER BY month")
    suspend fun allBudgets(): List<MonthlyBudgetEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setBudget(value: MonthlyBudgetEntity)
    @Query("DELETE FROM monthly_budgets WHERE month = :month")
    suspend fun deleteBudget(month: String)
    @Query("DELETE FROM monthly_budgets")
    suspend fun clearBudgets()

    @Query("""
        SELECT categoryId FROM transactions
        WHERE recipientKey = :key AND type = 'EXPENSE' AND categoryId IS NOT NULL
        ORDER BY occurredAt DESC, id DESC LIMIT 5
    """)
    suspend fun recentRecipientCategories(key: String): List<Long>

    @Query("SELECT * FROM accounts ORDER BY id") suspend fun allAccounts(): List<AccountEntity>
    @Query("SELECT * FROM categories ORDER BY id") suspend fun allCategories(): List<CategoryEntity>
    @Query("SELECT * FROM transactions WHERE id IN (:ids)")
    suspend fun linkedEntries(ids: List<Long>): List<TransactionEntity>

    suspend fun calendarEntries(events: List<CalendarEvent>): List<TransactionEntity> =
        events.flatMap { it.ids() }.distinct().chunked(500).flatMap { linkedEntries(it) }

    @Query(BALANCES)
    suspend fun balances(): List<AccountBalance>

    @Query(BALANCES + " WHERE accounts.id = :id")
    suspend fun balanceFor(id: Long): AccountBalance

    @Query("""SELECT COALESCE(SUM(CASE WHEN type='INCOME' THEN amountCents ELSE 0 END),0) AS income,
        COALESCE(SUM(CASE WHEN type='EXPENSE' THEN amountCents ELSE 0 END),0) AS expenses
        FROM transactions WHERE occurredAt BETWEEN :start AND :end""")
    suspend fun totals(start: Long, end: Long): com.grafito.finanzas.model.MonthlyTotals

    @Query("""SELECT categoryId, COUNT(*) AS count FROM transactions
        WHERE type=:type AND categoryId IS NOT NULL GROUP BY categoryId""")
    suspend fun frequencies(type: String): List<CategoryCount>

    @Query("""SELECT categoryId FROM transactions WHERE type=:type AND amountCents=:amount
        AND categoryId IS NOT NULL ORDER BY occurredAt DESC, id DESC LIMIT 1""")
    suspend fun suggestion(type: String, amount: Long): Long?

    @Query("""SELECT * FROM transactions WHERE occurredAt BETWEEN :start AND :end
        AND (:before IS NULL OR occurredAt < :end OR id < :before)
        ORDER BY occurredAt DESC, id DESC LIMIT :size""")
    suspend fun page(start: Long, end: Long, before: Long?, size: Int): List<TransactionEntity>

    // Only skip notes whose alphabet is fully covered by the search pattern.
    @Query("""SELECT * FROM transactions WHERE occurredAt BETWEEN :start AND :end
        AND (:before IS NULL OR occurredAt < :end OR id < :before)
        AND (note GLOB :pattern OR note GLOB '*[^ -~áéíóúüñÁÉÍÓÚÜÑ]*' OR instr(note, char(0)) > 0)
        ORDER BY occurredAt DESC, id DESC LIMIT 750""")
    suspend fun noteCandidates(start: Long, end: Long, before: Long?, pattern: String): List<TransactionEntity>

    @Query("""SELECT * FROM transactions WHERE (accountId = :account OR toAccountId = :account)
        AND occurredAt <= :end AND (:before IS NULL OR occurredAt < :end OR id < :before)
        ORDER BY occurredAt DESC, id DESC LIMIT 1000""")
    suspend fun accountPage(account: Long, end: Long, before: Long?): List<TransactionEntity>

    @Transaction
    suspend fun accountEntries(account: Long): List<TransactionEntity> {
        val rows = ArrayList<TransactionEntity>()
        do {
            val last = rows.lastOrNull()
            val batch = accountPage(account, last?.occurredAt ?: Long.MAX_VALUE, last?.id)
            rows.addAll(batch)
        } while (batch.size == 1000)
        return rows
    }

    @Insert suspend fun insertBatch(rows: List<TransactionEntity>)

    @Transaction
    suspend fun periodEntries(start: Long, end: Long): List<TransactionEntity> {
        val rows = ArrayList<TransactionEntity>()
        do {
            val last = rows.lastOrNull()
            val batch = page(start, last?.occurredAt ?: end, last?.id, 1500)
            rows.addAll(batch)
        } while (batch.size == 1500)
        return rows
    }

    suspend fun allTransactions(): List<TransactionEntity> = periodEntries(Long.MIN_VALUE, Long.MAX_VALUE)
    @Query("SELECT * FROM favorites ORDER BY id DESC") suspend fun allFavorites(): List<FavoriteEntity>
    @Query("SELECT * FROM settings WHERE id = 1") suspend fun currentSettings(): SettingsEntity?
    @Query("SELECT * FROM transactions WHERE id = :id") suspend fun transaction(id: Long): TransactionEntity?
    @Query("""
        SELECT EXISTS(SELECT 1 FROM transactions
        WHERE receiptFingerprint IN (:fingerprint, :operationFingerprint)
           OR bcpOperationFingerprint IN (:fingerprint, :operationFingerprint))
    """)
    suspend fun hasReceipt(fingerprint: String, operationFingerprint: String? = null): Boolean
    @Query("""
        UPDATE transactions SET bcpOperationFingerprint = :operationFingerprint
        WHERE receiptFingerprint = :fingerprint AND bcpOperationFingerprint IS NULL
    """)
    suspend fun attachBcpOperation(fingerprint: String, operationFingerprint: String): Int
    @Query("""
        UPDATE transactions SET categoryId = :category
        WHERE receiptFingerprint = :fingerprint AND type = 'EXPENSE'
          AND EXISTS (SELECT 1 FROM categories WHERE id = :category AND type = 'EXPENSE')
    """)
    suspend fun categorizeSharedExpense(fingerprint: String, category: Long): Int

    @Query("SELECT * FROM favorites WHERE id = :id") suspend fun favorite(id: Long): FavoriteEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setSettings(value: SettingsEntity)
    @Update suspend fun updateFavorite(value: FavoriteEntity)
    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM favorites") suspend fun clearFavorites()
    @Query("DELETE FROM settings") suspend fun clearSettings()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun accountsCount(): Int
    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :accountId OR toAccountId = :accountId")
    suspend fun countAccountTransactions(accountId: Long): Int

    @Insert suspend fun insertAccount(value: AccountEntity): Long
    @Insert suspend fun insertCategory(value: CategoryEntity): Long
    @Query("SELECT * FROM transactions WHERE type = 'EXPENSE' ORDER BY occurredAt DESC, id DESC LIMIT 1")
    suspend fun latestExpense(): TransactionEntity?

    @Insert suspend fun insertTransaction(value: TransactionEntity): Long
    @Insert suspend fun restoreTransaction(value: TransactionEntity): Long
    @Update suspend fun updateTransaction(value: TransactionEntity)
    @Delete suspend fun deleteTransaction(value: TransactionEntity)
    @Delete suspend fun deleteAccount(value: AccountEntity)
    @Insert suspend fun insertFavorite(value: FavoriteEntity): Long
    @Delete suspend fun deleteFavorite(value: FavoriteEntity)
}
