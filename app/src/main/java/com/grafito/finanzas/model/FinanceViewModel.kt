package com.grafito.finanzas.model

import android.app.Application
import androidx.room.withTransaction
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.grafito.finanzas.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.time.ZoneId

/** Una única fuente de verdad reactiva para las pantallas del MVP. */
data class FinanceState(
    val accounts: List<AccountEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val favorites: List<FavoriteEntity> = emptyList(),
    val isLoaded: Boolean = false,
    val defaultAccountId: Long? = null,
    val balances: Map<Long, Long> = emptyMap(),
    val homeMonth: YearMonth? = null,
    val homeZone: ZoneId? = null,
    val homeIncome: Long = 0,
    val homeExpenses: Long = 0,
    val goals: List<Goal> = emptyList(),
    val events: List<CalendarEvent> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val archive: FinanceDao? = null,
    val revision: Long = 0,
    val lastExpense: TransactionEntity? = null,
    val calendarEntries: List<TransactionEntity>? = null
)

val FinanceState.available get() = balances.values.sum() - goals.sumOf { it.reserved }

private data class LedgerOverview(
    val accounts: List<AccountEntity>, val entries: List<TransactionEntity>,
    val balances: Map<Long, Long>, val month: YearMonth, val zone: ZoneId, val totals: MonthlyTotals,
    val paged: Boolean = false, val lastExpense: TransactionEntity? = null
)

class FinanceViewModel(application: Application) : AndroidViewModel(application) {
    private val database = FinanceDatabase.get(application)
    internal val budgets = database.budgets
    private val dao = database.dao()
    private val preferences = UserPreferences(application)
    private val repository = database.repository
    private val initialized = MutableStateFlow(false)
    private val refresh = MutableStateFlow(0)
    val dataGeneration = MutableStateFlow(0)
    val loadError = MutableStateFlow(false)
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val errors = _errors.asSharedFlow()

    internal val homeLayout = preferences.homeLayout
        .catch { _errors.emit("No se pudo leer el diseño de Inicio."); emit(HomeLayout()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    internal suspend fun saveHomeLayout(value: HomeLayout) = safely(false) {
        preferences.setHomeLayout(value)
        true
    }

    val openQuickOnLaunch = preferences.openQuickOnLaunch.map { it as Boolean? }
        .catch { _errors.emit("No se pudieron leer tus preferencias."); emit(false) }.stateIn(
        viewModelScope, SharingStarted.Eagerly, null
    )

    private val revisions = java.util.concurrent.atomic.AtomicLong()
    val dashboard = observe(true)
    val state = observe(false)

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observe(compact: Boolean) = refresh.flatMapLatest {
        // Avoid racing the first dashboard query against catalog initialization.
        initialized.first { it }
        val ledger = database.invalidationTracker.createFlow("accounts", "transactions").mapLatest {
            database.withTransaction {
                val zone = ZoneId.systemDefault()
                val month = YearMonth.now(zone)
                val range = FinanceMath.monthRange(month, zone)
                val accounts = dao.allAccounts()
                val entries = if (compact) dao.page(Long.MIN_VALUE, Long.MAX_VALUE, null, 51)
                    else dao.allTransactions()
                if (compact && entries.size > 50) {
                    LedgerOverview(
                        accounts, entries.take(50), dao.balances().associate { it.id to it.balance },
                        month, zone, dao.totals(range.first, range.last), true, dao.latestExpense()
                    )
                } else LedgerOverview(
                    accounts, entries, FinanceMath.accountBalances(accounts, entries), month, zone,
                    FinanceMath.monthlyTotals(entries, range)
                )
            }
        }
        combine(ledger, dao.categories(), dao.favorites(), dao.settings(), dao.goals()) { current, categories, favorites, settings, goals ->
            FinanceState(
                current.accounts, current.entries, categories, favorites,
                defaultAccountId = settings?.defaultAccountId ?: current.accounts.firstOrNull()?.id,
                balances = current.balances, homeMonth = current.month, homeZone = current.zone,
                archive = dao.takeIf { current.paged }, lastExpense = current.lastExpense,
                revision = if (current.paged) revisions.incrementAndGet() else 0,
                goals = goals, homeIncome = current.totals.income, homeExpenses = current.totals.expenses
            )
        }.combine(dao.events()) { data, events ->
            val linked = if (data.archive == null) null else dao.calendarEntries(events)
            data.copy(events = events, calendarEntries = linked)
        }
            .combine(dao.debts()) { data, debts -> data.copy(debts = debts) }
            .catch { loadError.value = true }
    }.combine(initialized) { data, ready -> data.copy(isLoaded = ready) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, 0), FinanceState())

    init { retryInitialization() }

    fun refreshPeriod() { refresh.value += 1 }

    fun retryInitialization() { viewModelScope.launch {
        loadError.value = false
        refresh.value += 1
        safely(false) { database.initialize(); initialized.value = true; true }.also { if (!it) loadError.value = true }
    } }

    private suspend fun <T> safely(fallback: T, action: suspend () -> T): T = try { action() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { _errors.emit("No se pudo completar la operación. Tus datos guardados se conservan. Inténtalo de nuevo."); fallback }

    fun updateOpenQuick(value: Boolean) { viewModelScope.launch { safely(Unit) { preferences.setOpenQuick(value) } } }
    fun updateDefaultAccount(id: Long) { viewModelScope.launch { safely(Unit) { repository.setDefaultAccount(id) } } }
    fun updateFavoriteAccount(favorite: FavoriteEntity, id: Long) { viewModelScope.launch { safely(Unit) { repository.setFavoriteAccount(favorite, id) } } }

    suspend fun changeDebt(before: Debt?, after: Debt?) = safely(false) {
        repository.changeDebt(before, after)
    }

    suspend fun calendar(change: CalendarChange) = safely(false) {
        repository.calendar(change)
        true
    }

    internal suspend fun confirmVoice(command: VoiceCommand): String? =
        safely("No se pudo guardar. Revisa los datos.") { repository.confirmVoice(command) }

    suspend fun changeGoal(before: Goal?, after: Goal?): String? =
        safely("No se pudo guardar la meta.") { repository.changeGoal(before, after) }

    suspend fun addAccount(name: String, openingBalance: Long = 0L): Boolean {
        return safely(false) { repository.addAccount(name, openingBalance) }
    }

    suspend fun addEntry(
        type: String,
        cents: Long,
        accountId: Long,
        categoryId: Long?,
        note: String,
        existing: TransactionEntity? = null,
        favoriteTitle: String? = null,
        sourceFavoriteId: Long? = null,
        occurredAt: Long? = null
    ): TransactionEntity? {
        return safely(null) { repository.addEntry(type, cents, accountId, categoryId, note, existing, favoriteTitle, sourceFavoriteId, occurredAt) }
    }

    suspend fun transfer(cents: Long, from: Long, to: Long, note: String, occurredAt: Long? = null): TransactionEntity? {
        return safely(null) { repository.transfer(cents, from, to, note, occurredAt) }
    }

    suspend fun addFavorite(title: String, cents: Long, accountId: Long, categoryId: Long?): Boolean =
        safely(false) { repository.addFavorite(title, cents, accountId, categoryId) }

    suspend fun removeFavorite(favorite: FavoriteEntity) = safely(Unit) { repository.removeFavorite(favorite) }
    suspend fun deleteEntry(entry: TransactionEntity): Boolean = safely(false) { repository.deleteEntry(entry); true }
    suspend fun restoreEntry(entry: TransactionEntity): Boolean = safely(false) { repository.restoreEntry(entry); true }

    suspend fun deleteAccount(account: AccountEntity): Boolean {
        return safely(false) { repository.deleteAccount(account) }
    }

    internal fun invalidatePendingActions() {
        dataGeneration.update { it + 1 }
    }
}
