package com.grafito.finanzas

import com.grafito.finanzas.ui.theme.FrancaSize

import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.CalendarMonth
import com.grafito.finanzas.notifications.CalendarWorker

import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import com.grafito.finanzas.ui.screens.SettingsPage
import com.grafito.finanzas.ui.components.FrancaPages
import com.grafito.finanzas.ui.components.FrancaBrand
import android.animation.ValueAnimator
import android.os.Bundle
import android.content.Intent
import com.grafito.finanzas.notifications.BudgetMonitor
import com.grafito.finanzas.notifications.DailySummaryWorker
import com.grafito.finanzas.model.weekStart
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.grafito.finanzas.ui.components.QuickAction
import com.grafito.finanzas.ui.components.QuickActions
import com.grafito.finanzas.receipts.BcpReceiptActivity
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import com.grafito.finanzas.notifications.YapeNotificationListener
import com.grafito.finanzas.notifications.YapeListenerRecovery
import com.grafito.finanzas.ui.screens.*
import com.grafito.finanzas.ui.components.FloatingNavigationBar
import com.grafito.finanzas.ui.components.FrancaCue
import com.grafito.finanzas.ui.components.FrancaSplash
import com.grafito.finanzas.ui.components.NavigationDestination
import com.grafito.finanzas.ui.components.MovementNotice
import com.grafito.finanzas.ui.components.MovementFeedbackHost
import com.grafito.finanzas.ui.components.LocalFrancaSounds
import com.grafito.finanzas.ui.components.ProvideFrancaSounds
import com.grafito.finanzas.ui.components.TransferDetailDialog
import com.grafito.finanzas.ui.components.movementSavedMessage
import com.grafito.finanzas.ui.components.FrancaProtectedContent
import com.grafito.finanzas.ui.theme.FrancaWindowTheme
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch
import androidx.lifecycle.lifecycleScope

private enum class Tab { HOME, HISTORY, ACCOUNTS, REPORTS, SETTINGS }

class MainActivity : ComponentActivity() {
    private var weeklyRequested by mutableStateOf<Int?>(null)
    private var summaryDay by mutableStateOf<Long?>(null)

    private fun readSummaryIntent(intent: Intent) {
        if (intent.action != DailySummaryWorker.OPEN) return
        val today = LocalDate.now().toEpochDay()
        weeklyRequested = if (intent.getBooleanExtra(DailySummaryWorker.WEEKLY, false))
            intent.getIntExtra(DailySummaryWorker.MINUTE, 1260).coerceIn(0, 1439) else null
        summaryDay = intent.getLongExtra(DailySummaryWorker.DAY, today).takeIf { it in today - (if (weeklyRequested != null) 8 else 2)..today }
    }

    private var widgetRequest by mutableStateOf<String?>(null)
    private fun readWidget(intent: Intent) {
        if (intent.component?.className == com.grafito.finanzas.widgets.FrancaWidget.LAUNCH) {
            widgetRequest = intent.action
        }
    }

    private var calendarIntent by mutableStateOf<Intent?>(null)
    private var openBudget by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readWidget(intent)
        if (intent.action == CalendarWorker.OPEN) calendarIntent = intent
        readSummaryIntent(intent)
        if (intent.action == BudgetMonitor.OPEN) openBudget = true
    }

    override fun onResume() {
        super.onResume()
        YapeNotificationListener.requestConnection(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.grafito.finanzas.receipts.SharedReceiptReader.cleanOrphanedPdfs(applicationContext)
        }
        if (savedInstanceState == null) {
            readWidget(intent)
            if (intent.action == CalendarWorker.OPEN) calendarIntent = intent
            openBudget = intent.action == BudgetMonitor.OPEN
            readSummaryIntent(intent)
        }
        for (weekly in listOf(false, true)) lifecycleScope.launch {
            UserPreferences(applicationContext).summarySchedule(weekly)
                .catch { if (it !is java.io.IOException) throw it }
                .collect { DailySummaryWorker.schedule(applicationContext, it) }
        }
        lifecycleScope.launch {
            UserPreferences(applicationContext).yapeCapture.map { it.enabledSince > 0 }
                .distinctUntilChanged().catch { if (it !is java.io.IOException) throw it }
                .collect { YapeListenerRecovery.schedule(applicationContext, it) }
        }
        setContent {
            ProvideFrancaSounds {
                FrancaWindowTheme(window) {
                    var introStarted by remember { mutableStateOf(savedInstanceState != null) }
                    FrancaProtectedContent(this@MainActivity) {
                        val vm: FinanceViewModel = viewModel()
                        val yape: YapePaymentsViewModel = viewModel(factory = YapePaymentsViewModel.Factory)
                        var showIntro by remember {
                            mutableStateOf(!introStarted && ValueAnimator.areAnimatorsEnabled())
                        }
                        Box(Modifier.fillMaxSize()) {
                            val screenSemantics = if (showIntro) {
                                Modifier.clearAndSetSemantics { hideFromAccessibility() }
                            } else Modifier
                            Box(Modifier.fillMaxSize().then(screenSemantics)) {
                                MainApp(vm, yape, showIntro, openBudget, summaryDay, weeklyRequested, calendarIntent, { calendarIntent = null }, widgetRequest, { widgetRequest = null }) {
                                    openBudget = false
                                    summaryDay = null
                                }
                            }
                            if (showIntro) {
                                SideEffect { introStarted = true }
                                FrancaSplash(Modifier.matchParentSize()) { showIntro = false }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Retain the original version of a draft across recreation, even if Room emits a newer row.
private val movementSaver = androidx.compose.runtime.saveable.mapSaver<TransactionEntity?>(
    save = { row ->
        if (row == null) emptyMap() else mapOf(
            "id" to row.id, "type" to row.type, "amount" to row.amountCents,
            "account" to row.accountId, "destination" to row.toAccountId, "category" to row.categoryId,
            "note" to row.note, "time" to row.occurredAt, "receipt" to row.receiptFingerprint,
            "operation" to row.bcpOperationFingerprint, "recipient" to row.recipientKey)
    },
    restore = { saved ->
        if (saved.isEmpty()) null else TransactionEntity(
            id = saved["id"] as Long, type = saved["type"] as String, amountCents = saved["amount"] as Long,
            accountId = saved["account"] as Long, toAccountId = saved["destination"] as Long?,
            categoryId = saved["category"] as Long?, note = saved["note"] as String, occurredAt = saved["time"] as Long,
            receiptFingerprint = saved["receipt"] as String?, bcpOperationFingerprint = saved["operation"] as String?,
            recipientKey = saved["recipient"] as String?)
    }
)

@Composable
private fun MainApp(vm: FinanceViewModel, yape: YapePaymentsViewModel, introVisible: Boolean,
                    budgetRequested: Boolean, requestedDay: Long?, weeklyRequested: Int?, calendarRequest: Intent?, clearRequest: () -> Unit, widgetRequest: String?, handledWidget: () -> Unit, consumed: () -> Unit) {
    val budget by vm.budgets.state.collectAsStateWithLifecycle()
    androidx.lifecycle.compose.LifecycleResumeEffect(vm) {
        vm.budgets.refreshDate()
        onPauseOrDispose { }
    }
    val preview by vm.dashboard.collectAsStateWithLifecycle()
    val pendingYape by yape.pending.collectAsStateWithLifecycle()
    val homeLayout by vm.homeLayout.collectAsStateWithLifecycle()
    var homeEvent by remember { mutableStateOf<Intent?>(null) }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    val calendarContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(preview.events, preview.isLoaded) {
        if (preview.isLoaded) CalendarWorker.schedule(calendarContext, preview.events.any { it.lead >= 0 })
    }
    LaunchedEffect(calendarRequest, preview.isLoaded) {
        if (calendarRequest != null && preview.isLoaded) calendarOpen = true
    }
    var calendarDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var reconcileId by rememberSaveable { mutableStateOf<Long?>(null) }
    var proposal by rememberSaveable(stateSaver = movementSaver) { mutableStateOf<TransactionEntity?>(null) }
    var insightsOpen by rememberSaveable { mutableStateOf(false) }
    var questionsOpen by rememberSaveable { mutableStateOf(false) }
    var showDebts by rememberSaveable { mutableStateOf(false) }
    var goalPage by rememberSaveable { mutableStateOf<String?>(null) }
    var customizeHome by rememberSaveable { mutableStateOf(false) }
    val openQuickOnLaunch by vm.openQuickOnLaunch.collectAsStateWithLifecycle()
    val loadError by vm.loadError.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }
    var currentTab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var requestedSettingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var settingsRequest by rememberSaveable { mutableIntStateOf(0) }
    var previousTab by rememberSaveable { mutableStateOf(Tab.HOME) }
    fun openSettings(page: SettingsPage? = null) {
        if (currentTab != Tab.SETTINGS) previousTab = currentTab
        if (page != null || currentTab == Tab.SETTINGS) {
            requestedSettingsPage = page
            settingsRequest++
        }
        currentTab = Tab.SETTINGS
    }
    BackHandler(enabled = currentTab == Tab.SETTINGS) { currentTab = previousTab }
    var historyOrigin by rememberSaveable { mutableStateOf(Tab.HOME) }
    BackHandler(enabled = currentTab != Tab.HOME && currentTab != Tab.SETTINGS) {
        currentTab = if (currentTab == Tab.HISTORY) historyOrigin else Tab.HOME
    }
    val tabStates = rememberSaveableStateHolder()
    var actionsOpen by remember { mutableStateOf(false) }
    var quickTransfer by rememberSaveable { mutableStateOf(false) }
    var quickAction by rememberSaveable { mutableStateOf<QuickAction?>(null) }
    val context = LocalContext.current
    val receiptPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val receipt = Intent(context, BcpReceiptActivity::class.java)
                .setAction(Intent.ACTION_SEND)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(receipt)
        }
    }
    var showQuick by rememberSaveable { mutableStateOf(false) }
    var createShortcut by rememberSaveable { mutableStateOf(false) }
    var sourceShortcutId by rememberSaveable { mutableStateOf<Long?>(null) }
    var registerAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var repeatId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by rememberSaveable(stateSaver = movementSaver) { mutableStateOf<TransactionEntity?>(null) }
    var transferId by rememberSaveable { mutableStateOf<Long?>(null) }
    var yapeReviewId by rememberSaveable { mutableStateOf<String?>(null) }
    var showYapeInbox by rememberSaveable { mutableStateOf(false) }
    var highlightedEntryId by remember { mutableStateOf<Long?>(null) }
    var dailyDialog by rememberSaveable { mutableStateOf<Long?>(null) }
    val zone = java.time.ZoneId.systemDefault()
    LaunchedEffect(preview.isLoaded, preview.homeMonth, preview.homeZone, zone, java.time.YearMonth.now(zone)) {
        if (preview.isLoaded && (preview.homeMonth != java.time.YearMonth.now(zone) || preview.homeZone != zone)) {
            vm.refreshPeriod()
        }
    }
    val needsFull = currentTab == Tab.SETTINGS || calendarOpen || reconcileId != null ||
        questionsOpen || insightsOpen || dailyDialog != null || yapeReviewId != null ||
        showYapeInbox || editing != null || transferId != null || repeatId != null
    val data = if (preview.archive != null && needsFull && !loadError) {
        val full by vm.state.collectAsStateWithLifecycle()
        if (!full.isLoaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return
        }
        full
    } else preview
    val repeated = repeatId?.let { id -> data.transactions.find { it.id == id } }
    val staleEdit = remember(editing, data.transactions, data.isLoaded) {
        data.isLoaded && editing?.let { original -> data.transactions.none { it == original } } == true
    }
    val sourceShortcut = sourceShortcutId?.let { id -> remember(data.favorites, id) { data.favorites.find { it.id == id } } }
    val transferSelected = transferId?.let { id -> remember(data.transactions, id) { data.transactions.find { it.id == id } } }
    val historyCache = remember(data.revision, data.transactions, data.accounts, data.categories) {
        HistoryCache(data)
    }
    val reportCache = remember(data.revision, data.transactions) { ScreenResultCache<ReportRequest, ReportOverview>() }
    var notice by remember { mutableStateOf<MovementNotice?>(null) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val playSound = LocalFrancaSounds.current
    var checkedLaunch by rememberSaveable { mutableStateOf(false) }
    var weeklyDialog by rememberSaveable { mutableStateOf<Int?>(null) }
    var historyCutoff by rememberSaveable { mutableStateOf<Int?>(null) }
    var historyEnd by rememberSaveable { mutableStateOf<Long?>(null) }
    var historyDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var historyAccount by rememberSaveable { mutableStateOf<Long?>(null) }
    var historyVisit by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(requestedDay, weeklyRequested) {
        if (requestedDay != null) {
            checkedLaunch = true
            weeklyDialog = weeklyRequested
            dailyDialog = requestedDay
            consumed()
        }
    }
    var budgetVisit by rememberSaveable { mutableIntStateOf(0) }
    fun openReportBudget() {
        checkedLaunch = true
        budgetVisit++
        currentTab = Tab.REPORTS
    }
    LaunchedEffect(budgetRequested) {
        if (budgetRequested) {
            openReportBudget()
            consumed()
        }
    }
    val isHome = currentTab == Tab.HOME
    LaunchedEffect(vm) { vm.errors.collect { notice = MovementNotice(it, error = true) } }
    val generation by vm.dataGeneration.collectAsStateWithLifecycle()
    LaunchedEffect(generation) {
        notice = null
        highlightedEntryId = null
    }
    LaunchedEffect(highlightedEntryId) {
        if (highlightedEntryId != null) {
            delay(4_000)
            highlightedEntryId = null
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { yape.refreshPending() }
    val destinations = listOf(
        NavigationDestination(stringResource(R.string.nav_home), Icons.Outlined.Home, Icons.Filled.Home),
        NavigationDestination(stringResource(R.string.nav_movements), Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong),
        NavigationDestination(stringResource(R.string.nav_accounts), Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
        NavigationDestination(stringResource(R.string.nav_reports), Icons.Outlined.BarChart, Icons.Filled.BarChart)
    )

    LaunchedEffect(data.isLoaded, data.accounts.size, openQuickOnLaunch, introVisible) {
        if (!introVisible && data.isLoaded && data.accounts.isNotEmpty() && openQuickOnLaunch != null && !checkedLaunch) {
            checkedLaunch = true
            if (widgetRequest == null && openQuickOnLaunch == true && calendarRequest == null && !calendarOpen && !budgetRequested && requestedDay == null) showQuick = true
        }
    }

    fun closeRegister() {
        proposal = null
        calendarDay = null
        quickAction = null
        showQuick = false
        repeatId = null
        editing = null
        sourceShortcutId = null
        registerAccountId = null
        createShortcut = false
    }

    LaunchedEffect(staleEdit, saving) {
        if (staleEdit && !saving) {
            closeRegister()
            notice = MovementNotice("El movimiento cambió. Vuelve a abrirlo para editarlo.", error = true)
        }
    }

    fun openCreate(asShortcut: Boolean = false, fromShortcut: FavoriteEntity? = null, accountId: Long? = null) {
        playSound(FrancaCue.TAP)
        repeatId = null
        editing = null
        sourceShortcutId = fromShortcut?.id
        registerAccountId = accountId
        createShortcut = asShortcut
        showQuick = true
    }
    LaunchedEffect(widgetRequest, data.isLoaded, data.accounts.size, introVisible) {
        val request = widgetRequest ?: return@LaunchedEffect
        if (introVisible || !data.isLoaded || data.accounts.isEmpty()) return@LaunchedEffect
        checkedLaunch = true
        // Preserve any unfinished entry when the launcher returns to an open form.
        if (!showQuick && editing == null) {
            when (request) {
                "register", "voice" -> {
                    quickAction = if (request == "voice") QuickAction.VOICE else null
                    openCreate()
                }
                "home" -> currentTab = Tab.HOME
            }
        }
        handledWidget()
    }

    fun openEdit(item: TransactionEntity) {
        playSound(FrancaCue.TAP)
        if (item.type == EntryType.TRANSFER) transferId = item.id
        else {
            repeatId = null
            editing = item
            sourceShortcutId = null
            registerAccountId = null
            createShortcut = false
            showQuick = true
        }
    }

    fun showUndoNotice(message: String, undo: suspend () -> Unit) {
        val generation = vm.dataGeneration.value
        lateinit var current: MovementNotice
        current = MovementNotice(message) {
            if (notice === current) {
                notice = null
                scope.launch { if (generation == vm.dataGeneration.value) undo() }
            }
        }
        notice = current
    }

    fun deleteWithUndo(item: TransactionEntity) {
        scope.launch {
            if (!vm.deleteEntry(item)) return@launch
            val message = if (item.type == EntryType.TRANSFER) "Transferencia eliminada" else "Movimiento eliminado"
            showUndoNotice(message) {
                if (vm.restoreEntry(item)) highlightedEntryId = item.id
            }
        }
    }
    val historyActions = HistoryActions(
        repeat = { item -> openCreate(); repeatId = item.id },
        delete = ::deleteWithUndo
    )

    fun feedbackWithUndo(
        entry: TransactionEntity,
        message: String,
        undo: suspend () -> Boolean = { vm.deleteEntry(entry) }
    ) {
        highlightedEntryId = entry.id
        showUndoNotice(message) {
            if (undo() && highlightedEntryId == entry.id) highlightedEntryId = null
        }
    }

    fun feedbackForYape(confirmation: YapeConfirmation) {
        scope.launch {
            feedbackWithUndo(confirmation.transaction, movementSavedMessage(confirmation.transaction.type)) {
                val undone = yape.undo(confirmation)
                if (!undone) notice = MovementNotice("El movimiento o el aviso cambió. Revisa tus movimientos.", error = true)
                undone
            }
        }
    }

    val saveTransfer: suspend (Long, Long, Long, String) -> Boolean = { cents, from, to, note ->
        val entry = vm.transfer(cents, from, to, note)
        if (entry != null) {
            playSound(FrancaCue.SAVED)
            feedbackWithUndo(entry, "Transferencia registrada")
        }
        entry != null
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = (if (isHome) Modifier.widthIn(max = FrancaSize.page) else Modifier).fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            topBar = {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = FrancaSize.gutter).heightIn(min = FrancaSize.touch),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f)) { FrancaBrand() }
                    Row {
                        if (isHome && !showYapeInbox && homeLayout != null && data.isLoaded) {
                            IconButton(onClick = { questionsOpen = true }) {
                                Icon(Icons.Outlined.AutoAwesome, "Franca Inteligente", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { goalPage = "" }) {
                                Icon(androidx.compose.material.icons.Icons.Outlined.Savings, "Abrir metas de ahorro")
                            }
                            IconButton(onClick = { customizeHome = true }) {
                                Icon(Icons.Outlined.Tune, "Personalizar Inicio", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (currentTab == Tab.REPORTS && data.isLoaded) {
                            IconButton({ insightsOpen = true }) {
                                Icon(Icons.Outlined.Insights, "Centro de inteligencia financiera", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (currentTab == Tab.HISTORY && data.isLoaded) {
                            IconButton({ calendarOpen = true }) { Icon(Icons.Outlined.CalendarMonth, "Calendario financiero") }
                        }
                        if (currentTab == Tab.SETTINGS) {
                            IconButton(onClick = { currentTab = previousTab }) {
                                Icon(Icons.Outlined.Close, "Cerrar ajustes")
                            }
                        } else FilledTonalIconButton(onClick = { openSettings() }) {
                            Icon(Icons.Outlined.Settings, stringResource(R.string.nav_settings))
                        }
                    }
                }
            },
            bottomBar = {
                val register: (() -> Unit)? = if (!loadError && data.isLoaded && data.accounts.isNotEmpty()) {
                    { openCreate() }
                } else null
                FloatingNavigationBar(destinations, currentTab.ordinal, onRegister = register,
                    onExpand = { actionsOpen = true }) {
                        historyOrigin = Tab.HOME
                        currentTab = Tab.entries[it]
                    }
            }
        ) { padding ->
            FrancaPages(
                destination = currentTab,
                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                forward = { from, to -> to.ordinal > from.ordinal }
            ) { tab ->
                tabStates.SaveableStateProvider(tab.name) {
                    val page = Modifier.widthIn(max = FrancaSize.page)
                    when {
                        loadError -> Column(page.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.main_no_se_pudieron_cargar_tus_datos))
                            Button(onClick = vm::retryInitialization) { Text(stringResource(R.string.action_retry)) }
                        }
                        !data.isLoaded || data.accounts.isEmpty() || (tab == Tab.HOME && homeLayout == null) -> {
                            if (!introVisible) {
                                val layout = when (tab) {
                                    Tab.HOME, Tab.REPORTS, Tab.ACCOUNTS -> SkeletonLayout.SUMMARY
                                    else -> SkeletonLayout.MOVEMENTS
                                }
                                FrancaSkeleton(layout, page.padding(horizontal = FrancaSize.gutter, vertical = 12.dp))
                            }
                        }
                        else -> when (tab) {
                            Tab.HOME -> {
                                HomeScreen(
                                    onCalendar = { event ->
                                        homeEvent = event?.let { Intent().putExtra("date", it.day).putExtra("target", it.id) }
                                        calendarOpen = true
                                    },
                                    onDebts = { showDebts = true },
                                    onGoals = { goalPage = it.orEmpty() },
                                    layout = requireNotNull(homeLayout),
                                    data = data,
                                    pendingYape = pendingYape,
                                    budget = budget, onBudget = ::openReportBudget,
                                    highlightedEntryId = highlightedEntryId,
                                    modifier = page,
                                    showYapeInbox = showYapeInbox,
                                    reviewingYape = yapeReviewId != null,
                                    onOpenYapeInbox = { playSound(FrancaCue.TAP); showYapeInbox = true },
                                    onCloseYapeInbox = { showYapeInbox = false },
                                    onRetryYapeInbox = yape::refreshPending,
                                    onReviewYape = { playSound(FrancaCue.TAP); yapeReviewId = it },
                                    onOpenYapeSettings = { openSettings(SettingsPage.YAPE) },
                                    onOpenBcpSettings = { openSettings(SettingsPage.BCP) },
                                    onOpenAccounts = { currentTab = Tab.ACCOUNTS },
                                    onNewFavorite = { openCreate(asShortcut = true) },
                                    onSeeAll = {
                                        historyOrigin = Tab.HOME
                                        historyAccount = null
                                        historyDay = null
                                        historyEnd = null
                                        historyCutoff = null
                                        historyVisit++
                                        currentTab = Tab.HISTORY
                                    },
                                    onSelect = { openEdit(it) },
                                    onFavorite = { openCreate(fromShortcut = it) }
                                )
                            }
                            Tab.HISTORY -> key(historyVisit) {
                                HistoryScreen(data, page, highlightedEntryId = highlightedEntryId,
                                    initialAccountId = historyAccount, initialDay = historyDay, initialEndDay = historyEnd, initialCutoff = historyCutoff,
                                    actions = historyActions, navigationCache = historyCache, onSelect = { openEdit(it) })
                            }
                            Tab.ACCOUNTS -> AccountsScreen(
                                onReconcile = { reconcileId = it },
                                onDebts = { showDebts = true },
                                data = data,
                                modifier = page,
                                onQuickAdd = { accountId -> openCreate(accountId = accountId) },
                                onHistory = { id ->
                                    historyOrigin = Tab.ACCOUNTS
                                    historyAccount = id
                                    historyCutoff = null
                                    historyDay = null
                                    historyEnd = null
                                    historyVisit++
                                    currentTab = Tab.HISTORY
                                },
                                onAddAccount = vm::addAccount,
                                onTransfer = saveTransfer,
                                onDeleteAccount = { account ->
                                    scope.launch {
                                        if (!vm.deleteAccount(account)) notice = MovementNotice("Conserva al menos una cuenta. Solo puedes borrar cuentas sin movimientos, metas ni eventos.", error = true)
                                    }
                                }
                            )
                            Tab.REPORTS -> key(budgetVisit) {
                                ReportsScreen(data, page, highlightedEntryId = highlightedEntryId,
                                    actions = historyActions, navigationCache = reportCache, budget = budget, prioritizeBudget = budgetVisit > 0, onSelect = { openEdit(it) })
                            }
                            Tab.SETTINGS -> SettingsScreen(
                                data = data,
                                openQuickOnLaunch = openQuickOnLaunch ?: true,
                                modifier = page,
                                onOpenQuickChanged = vm::updateOpenQuick,
                                onRemoveFavorite = { item -> scope.launch { vm.removeFavorite(item) } },
                                onDefaultAccountChanged = vm::updateDefaultAccount,
                                onFavoriteAccountChanged = vm::updateFavoriteAccount,
                                onBeforeRestore = vm::invalidatePendingActions,
                                yapePayments = yape,
                                requestedPage = requestedSettingsPage,
                                requestVersion = settingsRequest,
                                onYapeSaved = ::feedbackForYape
                            )
                        }
                    }
                }
            }
        }
        notice?.let { current ->
            MovementFeedbackHost(
                notice = current,
                modifier = Modifier.align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) { if (notice === current) notice = null }
        }
    }

    QuickActions(actionsOpen, onClose = { actionsOpen = false }) { action ->
        if (actionsOpen) {
            actionsOpen = false
            when (action) {
                QuickAction.TRANSFER -> if (data.accounts.size >= 2) quickTransfer = true else {
                    currentTab = Tab.ACCOUNTS
                    notice = MovementNotice("Agrega otra cuenta para transferir")
                }
                QuickAction.RECEIPT -> receiptPicker.launch(arrayOf("image/*", "application/pdf"))
                else -> {
                    quickAction = action
                    openCreate()
                }
            }
        }
    }
    if (quickTransfer && data.accounts.size >= 2) {
        val origin = data.accounts.firstOrNull { it.id == data.defaultAccountId } ?: data.accounts.first()
        TransferSheet(data.accounts, origin.id, saveTransfer, onDismiss = { quickTransfer = false })
    }

    if (calendarOpen) com.grafito.finanzas.ui.screens.FinancialCalendar(data, vm::calendar, calendarRequest ?: homeEvent, { homeEvent = null; clearRequest() }, onAdd = {
        calendarOpen = false
        calendarDay = it
        openCreate()
    }, onSelect = {
        calendarOpen = false
        openEdit(it)
    }, close = { calendarOpen = false; clearRequest() })
    data.accounts.find { it.id == reconcileId }?.let { account ->
        ReconcileDialog(account, data, onEdit = ::openEdit, onDraft = { item ->
            openCreate(accountId = item.accountId)
            proposal = item
            calendarDay = java.time.Instant.ofEpochMilli(item.occurredAt)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        }, close = { reconcileId = null })
    }
    if (questionsOpen) QuestionsDialog(data, budget, onInsights = { insightsOpen = true }) { questionsOpen = false }
    if (insightsOpen) FinancialCenter(data, budget) { insightsOpen = false }
    if (showDebts) DebtDialog(data.debts, vm::changeDebt) { showDebts = false }
    goalPage?.let { initial ->
        com.grafito.finanzas.ui.screens.GoalsDialog(data, budget, initial, vm::changeGoal) { goalPage = null }
    }
    if (customizeHome && isHome && homeLayout != null) {
        CustomizeHomeSheet(requireNotNull(homeLayout), onDismiss = { customizeHome = false }) { updated ->
            if (vm.saveHomeLayout(updated)) {
                customizeHome = false
                notice = MovementNotice("Inicio personalizado")
                true
            } else false
        }
    }

    dailyDialog?.takeIf { data.isLoaded && !introVisible }?.let { day ->
        SummaryDialog(data, LocalDate.ofEpochDay(day), weeklyDialog != null, weeklyDialog, onClose = { dailyDialog = null }) {
            dailyDialog = null
            historyAccount = null
            historyOrigin = Tab.HOME
            historyCutoff = weeklyDialog
            historyEnd = day
            historyDay = if (weeklyDialog != null) LocalDate.ofEpochDay(day).weekStart().toEpochDay() else day
            historyVisit++
            currentTab = Tab.HISTORY
        }
    }

    yapeReviewId?.takeIf { data.isLoaded || loadError }?.let { id ->
        ReviewYape(id, yape, data.accounts, data.categories, data.defaultAccountId, data.transactions,
            loadError = loadError, onSaved = { confirmation ->
                yapeReviewId = null
                feedbackForYape(confirmation)
            }
        ) { message ->
            yapeReviewId = null
            if (message != null) notice = MovementNotice(message)
        }
    }

    transferSelected?.let { entry ->
        TransferDetailDialog(
            amountCents = entry.amountCents,
            from = data.accounts.find { it.id == entry.accountId }?.name ?: "Cuenta de origen",
            to = data.accounts.find { it.id == entry.toAccountId }?.name ?: "Cuenta de destino",
            note = entry.note,
            onClose = { transferId = null },
            onDelete = {
                transferId = null
                deleteWithUndo(entry)
            }
        )
    }

    if (showQuick && !staleEdit && data.accounts.isNotEmpty() && (repeatId == null || repeated != null) && (sourceShortcutId == null || sourceShortcut != null)) {
        QuickAddSheet(
            data = data,
            editing = editing,
            repeated = repeated,
            proposal = proposal,
            sourceShortcut = sourceShortcut,
            initialDay = calendarDay,
            initialAccountId = registerAccountId,
            initialIncome = quickAction == QuickAction.INCOME,
            startVoice = quickAction == QuickAction.VOICE,
            confirmVoice = vm::confirmVoice,
            voiceSaved = { message ->
                playSound(FrancaCue.SAVED)
                notice = MovementNotice(message)
            },
            saving = saving,
            favoriteOnly = createShortcut,
            onDismiss = { if (!saving) closeRegister() },
            onSave = { old, type, cents, accountId, categoryId, note, favorite, destination, occurredAt ->
                if (saving) return@QuickAddSheet
                saving = true
                scope.launch {
                    val favoriteTitle = note.ifBlank { data.categories.find { it.id == categoryId }?.name ?: "Gasto frecuente" }
                    if (createShortcut) {
                        val created = try { vm.addFavorite(favoriteTitle, cents, accountId, categoryId) }
                            finally { saving = false }
                        if (created) {
                            closeRegister()
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            playSound(FrancaCue.SAVED)
                            notice = MovementNotice("Atajo guardado")
                        } else {
                            notice = MovementNotice("No se pudo guardar el atajo", error = true)
                        }
                        return@launch
                    }
                    val title = favoriteTitle.takeIf { favorite && old == null && type == EntryType.EXPENSE }
                    val entry = try {
                        if (type == EntryType.TRANSFER && destination != null)
                            vm.transfer(cents, accountId, destination, note, occurredAt)
                        else vm.addEntry(type, cents, accountId, categoryId, note, old, title, sourceShortcut?.id, occurredAt)
                    }
                        finally { saving = false }
                    if (entry == null) {
                        notice = MovementNotice("No se pudo guardar. Revisa la cuenta y el espacio disponible antes de reintentar.", error = true)
                    } else {
                        closeRegister()
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        playSound(FrancaCue.SAVED)
                        if (old == null) feedbackWithUndo(entry, movementSavedMessage(entry.type))
                        else {
                            highlightedEntryId = entry.id
                            notice = MovementNotice("Movimiento actualizado")
                        }
                    }
                }
            },
            onDelete = { item ->
                closeRegister()
                deleteWithUndo(item)
            }
        )
    }
}
