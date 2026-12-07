package com.grafito.finanzas

import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import com.grafito.finanzas.ui.screens.SettingsPage
import com.grafito.finanzas.ui.components.FrancaBrand
import android.animation.ValueAnimator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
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
    override fun onResume() {
        super.onResume()
        YapeNotificationListener.requestConnection(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                                MainApp(vm, yape, introVisible = showIntro)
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

@Composable
private fun MainApp(vm: FinanceViewModel, yape: YapePaymentsViewModel, introVisible: Boolean) {
    val data by vm.state.collectAsStateWithLifecycle()
    val pendingYape by yape.pending.collectAsStateWithLifecycle()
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
    val tabStates = rememberSaveableStateHolder()
    var showQuick by rememberSaveable { mutableStateOf(false) }
    var createShortcut by rememberSaveable { mutableStateOf(false) }
    var sourceShortcutId by rememberSaveable { mutableStateOf<Long?>(null) }
    var registerAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var transferId by rememberSaveable { mutableStateOf<Long?>(null) }
    var yapeReviewId by rememberSaveable { mutableStateOf<String?>(null) }
    var showYapeInbox by rememberSaveable { mutableStateOf(false) }
    var highlightedEntryId by remember { mutableStateOf<Long?>(null) }
    val editing = editingId?.let { id -> remember(data.transactions, id) { data.transactions.find { it.id == id } } }
    val sourceShortcut = sourceShortcutId?.let { id -> remember(data.favorites, id) { data.favorites.find { it.id == id } } }
    val transferSelected = transferId?.let { id -> remember(data.transactions, id) { data.transactions.find { it.id == id } } }
    val historyCache = remember(data.transactions, data.accounts, data.categories) {
        ScreenResultCache<HistoryRequest, Map<LocalDate, List<TransactionEntity>>>()
    }
    val reportCache = remember(data.transactions) { ScreenResultCache<ReportRequest, ReportOverview>() }
    val snackbars = remember { SnackbarHostState() }
    val saveNotices = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val playSound = LocalFrancaSounds.current
    var checkedLaunch by rememberSaveable { mutableStateOf(false) }
    val isHome = currentTab == Tab.HOME
    LaunchedEffect(vm) { vm.errors.collect { snackbars.showSnackbar(it) } }
    val generation by vm.dataGeneration.collectAsStateWithLifecycle()
    LaunchedEffect(generation) {
        snackbars.currentSnackbarData?.dismiss()
        saveNotices.currentSnackbarData?.dismiss()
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
        NavigationDestination(stringResource(R.string.nav_home), Icons.Outlined.Home),
        NavigationDestination(stringResource(R.string.nav_movements), Icons.AutoMirrored.Outlined.ReceiptLong),
        NavigationDestination(stringResource(R.string.nav_accounts), Icons.Outlined.AccountBalanceWallet),
        NavigationDestination(stringResource(R.string.nav_reports), Icons.Outlined.BarChart)
    )

    LaunchedEffect(data.isLoaded, data.accounts.size, openQuickOnLaunch, introVisible) {
        if (!introVisible && data.isLoaded && data.accounts.isNotEmpty() && openQuickOnLaunch != null && !checkedLaunch) {
            checkedLaunch = true
            if (openQuickOnLaunch == true) showQuick = true
        }
    }

    fun closeRegister() {
        showQuick = false
        editingId = null
        sourceShortcutId = null
        registerAccountId = null
        createShortcut = false
    }

    fun openCreate(asShortcut: Boolean = false, fromShortcut: FavoriteEntity? = null, accountId: Long? = null) {
        playSound(FrancaCue.TAP)
        editingId = null
        sourceShortcutId = fromShortcut?.id
        registerAccountId = accountId
        createShortcut = asShortcut
        showQuick = true
    }
    fun openEdit(item: TransactionEntity) {
        playSound(FrancaCue.TAP)
        if (item.type == EntryType.TRANSFER) transferId = item.id
        else {
            editingId = item.id
            sourceShortcutId = null
            registerAccountId = null
            createShortcut = false
            showQuick = true
        }
    }

    suspend fun feedbackWithUndo(
        entry: TransactionEntity,
        message: String,
        undo: suspend () -> Boolean = { vm.deleteEntry(entry) }
    ) {
        highlightedEntryId = entry.id
        val generation = vm.dataGeneration.value
        val result = saveNotices.showSnackbar(
            message, actionLabel = "Deshacer", withDismissAction = true, duration = SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed && generation == vm.dataGeneration.value) {
            if (undo() && highlightedEntryId == entry.id) highlightedEntryId = null
        }
    }

    fun feedbackForYape(confirmation: YapeConfirmation) {
        scope.launch {
            feedbackWithUndo(confirmation.transaction, movementSavedMessage(confirmation.transaction.type)) {
                val undone = yape.undo(confirmation)
                if (!undone) snackbars.showSnackbar("El movimiento o el aviso cambió. Revisa tus movimientos.")
                undone
            }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = (if (isHome) Modifier.widthIn(max = 620.dp) else Modifier).fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            snackbarHost = { SnackbarHost(snackbars) },
            topBar = {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp).heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    FrancaBrand()
                    IconButton(onClick = { openSettings() }) { Icon(Icons.Outlined.Settings, stringResource(R.string.nav_settings)) }
                }
            },
            bottomBar = {
                val register: (() -> Unit)? = if (!loadError && data.isLoaded && data.accounts.isNotEmpty()) {
                    { openCreate() }
                } else null
                FloatingNavigationBar(destinations, currentTab.ordinal, onRegister = register) { currentTab = Tab.entries[it] }
            }
        ) { padding ->
            tabStates.SaveableStateProvider(currentTab.name) {
                Box(
                    Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val page = Modifier.widthIn(max = 620.dp)
                    when {
                        loadError -> Column(page.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.main_no_se_pudieron_cargar_tus_datos))
                            Button(onClick = vm::retryInitialization) { Text(stringResource(R.string.action_retry)) }
                        }
                        !data.isLoaded || data.accounts.isEmpty() -> {
                            if (!introVisible) {
                                val layout = when (currentTab) {
                                    Tab.HOME, Tab.REPORTS, Tab.ACCOUNTS -> SkeletonLayout.SUMMARY
                                    else -> SkeletonLayout.MOVEMENTS
                                }
                                FrancaSkeleton(layout, page.padding(horizontal = 20.dp, vertical = 12.dp))
                            }
                        }
                        else -> when (currentTab) {
                            Tab.HOME -> {
                                HomeScreen(
                                    data = data,
                                    pendingYape = pendingYape,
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
                                    onSeeAll = { currentTab = Tab.HISTORY },
                                    onSelect = { openEdit(it) },
                                    onFavorite = { openCreate(fromShortcut = it) }
                                )
                            }
                            Tab.HISTORY -> HistoryScreen(data, page, highlightedEntryId = highlightedEntryId,
                                navigationCache = historyCache, onSelect = { openEdit(it) })
                            Tab.ACCOUNTS -> AccountsScreen(
                                data = data,
                                modifier = page,
                                onQuickAdd = { accountId -> openCreate(accountId = accountId) },
                                onAddAccount = vm::addAccount,
                                onTransfer = { cents, from, to, note ->
                                    val entry = vm.transfer(cents, from, to, note)
                                    if (entry != null) {
                                        playSound(FrancaCue.SAVED)
                                        scope.launch { feedbackWithUndo(entry, "Transferencia registrada") }
                                    }
                                    entry != null
                                },
                                onDeleteAccount = { account ->
                                    scope.launch {
                                        if (!vm.deleteAccount(account)) snackbars.showSnackbar("No se puede eliminar una cuenta con movimientos ni la única cuenta")
                                    }
                                }
                            )
                            Tab.REPORTS -> ReportsScreen(data, page, highlightedEntryId = highlightedEntryId,
                                navigationCache = reportCache, onSelect = { openEdit(it) })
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
        MovementFeedbackHost(
            state = saveNotices,
            modifier = Modifier.align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }

    yapeReviewId?.takeIf { data.isLoaded || loadError }?.let { id ->
        ReviewYape(id, yape, data.accounts, data.categories, data.defaultAccountId, data.transactions,
            loadError = loadError, onSaved = { confirmation ->
                yapeReviewId = null
                feedbackForYape(confirmation)
            }
        ) { message ->
            yapeReviewId = null
            if (message != null) scope.launch { snackbars.showSnackbar(message) }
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
                scope.launch {
                    if (!vm.deleteEntry(entry)) return@launch
                    val generation = vm.dataGeneration.value
                    val result = snackbars.showSnackbar("Transferencia eliminada", actionLabel = "Deshacer")
                    if (result == SnackbarResult.ActionPerformed && generation == vm.dataGeneration.value) vm.restoreEntry(entry)
                }
            }
        )
    }

    if (showQuick && data.accounts.isNotEmpty() && (sourceShortcutId == null || sourceShortcut != null)) {
        QuickAddSheet(
            data = data,
            editing = editing,
            sourceShortcut = sourceShortcut,
            initialAccountId = registerAccountId,
            saving = saving,
            favoriteOnly = createShortcut,
            onDismiss = { if (!saving) closeRegister() },
            onSave = { old, type, cents, accountId, categoryId, note, favorite ->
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
                            saveNotices.showSnackbar("Atajo guardado", withDismissAction = true)
                        } else {
                            snackbars.showSnackbar("No se pudo guardar el atajo")
                        }
                        return@launch
                    }
                    val title = favoriteTitle.takeIf { favorite && old == null && type == EntryType.EXPENSE }
                    val entry = try { vm.addEntry(type, cents, accountId, categoryId, note, old, title, sourceShortcut?.id) }
                        finally { saving = false }
                    if (entry == null) {
                        snackbars.showSnackbar("No se pudo guardar el movimiento")
                    } else {
                        closeRegister()
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        playSound(FrancaCue.SAVED)
                        if (old == null) feedbackWithUndo(entry, movementSavedMessage(entry.type))
                        else {
                            highlightedEntryId = entry.id
                            saveNotices.showSnackbar("Movimiento actualizado", withDismissAction = true)
                        }
                    }
                }
            },
            onDelete = { item ->
                closeRegister()
                scope.launch {
                    if (!vm.deleteEntry(item)) return@launch
                    val generation = vm.dataGeneration.value
                    val result = snackbars.showSnackbar("Movimiento eliminado", actionLabel = "Deshacer")
                    if (result == SnackbarResult.ActionPerformed && generation == vm.dataGeneration.value) vm.restoreEntry(item)
                }
            }
        )
    }
}
