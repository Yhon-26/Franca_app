package com.grafito.finanzas

import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.AccountEntity
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.model.FinanceState
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.ui.components.FloatingNavigationBar
import com.grafito.finanzas.ui.components.FrancaSkeleton
import com.grafito.finanzas.ui.components.SkeletonLayout
import com.grafito.finanzas.ui.components.MovementRow
import com.grafito.finanzas.ui.components.NavigationDestination
import com.grafito.finanzas.ui.screens.HistoryFilterControls
import com.grafito.finanzas.ui.screens.GroupedRegisterAmount
import com.grafito.finanzas.ui.screens.QuickAddSheet
import com.grafito.finanzas.ui.screens.ReportsScreen
import com.grafito.finanzas.ui.screens.TransferSheet
import com.grafito.finanzas.ui.screens.RegisterBody
import com.grafito.finanzas.ui.screens.amountAtEnd
import kotlinx.coroutines.CompletableDeferred
import com.grafito.finanzas.ui.theme.FrancaTheme
import com.grafito.finanzas.ui.theme.FrancaLightColors
import com.grafito.finanzas.ui.theme.FrancaDarkColors
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReadableFinanceUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val account = AccountEntity(1, "Ahorros para gastos familiares y emergencias")
    private val amount = Money.MAX_CENTS

    @Test fun largeTypeFitsHomeBalanceAndSectionAction() = balanceAt(320, 640, 2f)
    @Test fun tabletBalanceAndSectionAction() = balanceAt(800, 1100, 1.5f)
    @Test fun phoneBalanceAtOneAndHalf() = balanceAt(360, 720, 1.5f)

    private fun balanceAt(width: Int, height: Int, scale: Float) {
        compose.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(width.dp, height.dp)) then
                    DeviceConfigurationOverride.FontScale(scale)
            ) {
                FrancaTheme {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        com.grafito.finanzas.ui.screens.BalanceCard(listOf(account), mapOf(1L to -amount), 0, 0, true) {}
                        com.grafito.finanzas.ui.components.SectionTitle("Últimos movimientos", "Ver todos") {}
                    }
                }
            }
        }
        compose.onNodeWithText(Money.format(-amount), useUnmergedTree = true).assertTextFits()
        compose.onNodeWithText("Últimos movimientos").assertTextFits()
        compose.onNodeWithText("Ver todos").assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(48.dp)
    }

    @Test fun loadingIsOneAccessibleStatusAndLeavesWhenTheContentIsReady() {
        val loading = mutableStateOf(true)
        compose.setContent {
            FrancaTheme(darkTheme = true) {
                if (loading.value) FrancaSkeleton(SkeletonLayout.SUMMARY)
                else androidx.compose.material3.Text("Contenido disponible")
            }
        }
        val indicator = compose.onNodeWithContentDescription("Cargando contenido")
        indicator.assertIsDisplayed().assert(SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo, androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate))
        compose.runOnIdle { loading.value = false }
        indicator.assertDoesNotExist()
        compose.onNodeWithText("Contenido disponible").assertIsDisplayed()
    }

    @Test fun compactWidthAndLargeTextKeepFiltersAndMovementDetailsReadable() {
        val entry = TransactionEntity(1, EntryType.EXPENSE, amount, account.id, note = "Compra", occurredAt = 1)
        val tabs = listOf("Inicio", "Movimientos", "Cuentas", "Reportes")
        var cleared = false
        compose.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(320.dp, 640.dp)) then
                    DeviceConfigurationOverride.FontScale(2f)
            ) {
                FrancaTheme(darkTheme = false) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.padding(horizontal = 20.dp)) {
                            HistoryFilterControls(account, "Mes pasado", true, {}, {}, { cleared = true })
                            MovementRow(entry, null, mapOf(account.id to account), "Hoy", onClick = {})
                        }
                        FloatingNavigationBar(tabs.map { NavigationDestination(it, Icons.Outlined.AccountBalanceWallet) },
                            selectedIndex = 1, onRegister = {}, onSelect = {})
                    }
                }
            }
        }

        compose.onNodeWithText("Cuenta · " + account.name).assertIsDisplayed().assertIsSelected()
        compose.onNodeWithContentDescription("Limpiar filtros").assertHasClickAction().performClick()
        compose.runOnIdle { assertTrue(cleared) }

        val money = compose.onNodeWithText("−" + Money.format(amount), useUnmergedTree = true)
        val accountDetail = compose.onNodeWithText(account.name + " · Hoy", useUnmergedTree = true)
        val moneyBounds = money.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val accountBounds = accountDetail.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(moneyBounds.top >= accountBounds.bottom)
        money.assertTextFits()

        tabs.forEach { label ->
            compose.onNodeWithContentDescription(label).assertIsDisplayed().assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithContentDescription("Movimientos").assertIsSelected()
    }

    @Test fun semanticTextColorsMeetContrastInBothSchemes() {
        for (scheme in listOf(FrancaLightColors, FrancaDarkColors)) {
            val pairs = listOf(
                scheme.onSurfaceVariant to scheme.surfaceVariant,
                scheme.onSurfaceVariant to scheme.background,
                scheme.onPrimary to scheme.primary,
                scheme.onSecondaryContainer to scheme.secondaryContainer,
                scheme.inverseOnSurface to scheme.inverseSurface,
                scheme.error to scheme.surface,
                scheme.tertiary to scheme.surface
            )
            for ((foreground, background) in pairs) {
                val f = foreground.luminance() + 0.05f
                val b = background.luminance() + 0.05f
                assertTrue("Contrast for $foreground on $background", maxOf(f, b) / minOf(f, b) >= 4.5f)
            }
        }
    }

    @Test fun formattedRegisterAmountKeepsCursorAndDecimalSeparator() {
        for (separator in listOf('.', ',')) {
            val input = "1234567${separator}89"
            val formatted = GroupedRegisterAmount.filter(AnnotatedString(input))
            assertEquals("1\u202f234\u202f567${separator}89", formatted.text.text)
            for (offset in 0..input.length) {
                val afterGrouping = formatted.offsetMapping.originalToTransformed(offset)
                assertEquals(offset, formatted.offsetMapping.transformedToOriginal(afterGrouping))
            }
        }
    }

    @Test fun compactReportWithLargeTextShowsTotalsAndOpensExpenses() {
        val category = CategoryEntity(1, "Alimentación y compras para el hogar", "", EntryType.EXPENSE)
        val entry = TransactionEntity(1, EntryType.EXPENSE, amount, account.id, categoryId = category.id,
            note = "Gasto de prueba", occurredAt = System.currentTimeMillis())
        val data = FinanceState(accounts = listOf(account), categories = listOf(category), transactions = listOf(entry))
        compose.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(320.dp, 640.dp)) then
                    DeviceConfigurationOverride.FontScale(2f)
            ) {
                FrancaTheme(darkTheme = false) {
                    ReportsScreen(data, actions = com.grafito.finanzas.ui.screens.HistoryActions({}, {}), onSelect = {})
                }
            }
        }

        val balance = compose.onNodeWithText(Money.format(-amount))
        compose.waitUntil(10_000) { balance.isDisplayed() }
        balance.assertTextFits()
        val report = compose.onNode(hasScrollToIndexAction())
        report.performScrollToNode(hasText(category.name))
        val row = compose.onNodeWithText(category.name).assertIsDisplayed().assertHasClickAction()
        assertEquals("Ver movimientos de " + category.name,
            row.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        row.performClick()
        val expense = compose.onNodeWithText("Gasto de prueba")
        compose.waitUntil(10_000) { expense.isDisplayed() }
        expense.assertIsDisplayed()
    }

    @SdkSuppress(minSdkVersion = 29)
    @Test fun manualVoiceReviewsAllThreeTypesBeforeSaving() {
        var phrase = "Ayer gasté doce soles con cincuenta céntimos en taxi al trabajo en efectivo"
        val data = FinanceState(accounts = listOf(AccountEntity(1, "Efectivo"), AccountEntity(2, "Yape"),
            AccountEntity(3, "Interbank")), defaultAccountId = 2, categories = listOf(
            CategoryEntity(1, "Transporte", "", EntryType.EXPENSE), CategoryEntity(2, "Ventas", "", EntryType.INCOME)))
        val saved = mutableListOf<TransactionEntity>()
        val speech: suspend () -> String? = { phrase }
        compose.setContent {
            FrancaTheme(darkTheme = false) {
                androidx.compose.runtime.CompositionLocalProvider(
                    com.grafito.finanzas.ui.screens.LocalManualSpeech provides speech
                ) {
                    QuickAddSheet(data, editing = null, onDismiss = {}, onDelete = {},
                        onSave = { _, type, amount, account, category, note, _, to, time ->
                            saved.add(TransactionEntity(type = type, amountCents = amount, accountId = account,
                                categoryId = category, note = note, toAccountId = to, occurredAt = requireNotNull(time)))
                        })
                }
            }
        }
        val mic = compose.onNodeWithContentDescription("Dictar movimiento")
        mic.performClick()
        compose.waitUntil(10000) { compose.onNodeWithText("Ayer").isDisplayed() }
        assertTrue(saved.isEmpty())
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        check(app.packageName.endsWith(".validation"))
        fun preview(name: String) {
            compose.waitForIdle()
            Thread.sleep(600)
            val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
            try {
                java.io.File(app.getExternalFilesDir(null), name).outputStream().use {
                    image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            } finally { image.recycle() }
        }
        preview("voz-gasto.png")
        compose.onNodeWithText("Guardar gasto").performClick()
        val expense = saved.single()
        assertEquals(1250L, expense.amountCents)
        assertEquals(1L, expense.categoryId)
        assertEquals(1L, expense.accountId)
        assertEquals("Taxi al trabajo", expense.note)
        assertEquals(java.time.LocalDate.now().minusDays(1),
            java.time.Instant.ofEpochMilli(expense.occurredAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        phrase = "Gasté 10 o 20"
        mic.performClick()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithContentDescription("Monto").assertTextContains("12.50")
        phrase = "Me pagaron 200 soles por Yape por la venta de libros"
        mic.performClick()
        compose.onNodeWithText("Guardar ingreso").performClick()
        assertEquals(20000L, saved.last().amountCents)
        assertEquals(2L, saved.last().accountId)
        assertEquals(2L, saved.last().categoryId)
        assertEquals("Venta de libros", saved.last().note)
        phrase = "Transferí cien soles de Interbank a Yape"
        mic.performClick()
        preview("voz-transferencia.png")
        compose.onNodeWithText("Guardar transferencia").performClick()
        assertEquals(3, saved.size)
        assertEquals(EntryType.TRANSFER, saved.last().type)
        assertEquals(3L, saved.last().accountId)
        assertEquals(2L, saved.last().toAccountId)
        assertNull(saved.last().categoryId)
    }

    @Test fun compactPortraitKeepsDecimalRowVisible() {
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(320.dp, 350.dp))) {
                FrancaTheme(darkTheme = false) {
                    Column(Modifier.requiredSize(320.dp, 350.dp)) {
                        RegisterBody(true, amountAtEnd("12"), true, onKey = {}) {
                            Column(Modifier.weight(1f)) { androidx.compose.material3.Text("Monto") }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Monto").assertIsDisplayed()
        val first = compose.onNodeWithContentDescription("1").assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        for (key in listOf("Separador decimal", "0", "Borrar dígito")) {
            val last = compose.onNodeWithContentDescription(key).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
            assertTrue("Key $key has height ${last.height} vs ${first.height}", last.height >= first.height - 1f)
        }
    }

    @Test fun landscapePadLeavesFormAndSaveAccessible() {
        var pressed = ""
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(720.dp, 360.dp))) {
                FrancaTheme(darkTheme = false) {
                    Column(Modifier.requiredSize(720.dp, 360.dp)) {
                        RegisterBody(true, amountAtEnd("12"), true, onKey = { pressed = it }) {
                            androidx.compose.material3.Text("Formulario")
                        }
                        androidx.compose.material3.Text("Guardar")
                    }
                }
            }
        }
        val form = compose.onNodeWithText("Formulario").assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        val first = compose.onNodeWithContentDescription("1").assertIsDisplayed()
        assertTrue(first.fetchSemanticsNode().boundsInWindow.left > form.right)
        compose.onNodeWithContentDescription("0").assertIsDisplayed().performClick()
        compose.onNodeWithText("Guardar").assertIsDisplayed()
        compose.runOnIdle { assertEquals("0", pressed) }
    }

    @Test fun notesUseSystemKeyboardAndAmountReturnsToPad() {
        compose.setContent {
            FrancaTheme(darkTheme = false) {
                QuickAddSheet(FinanceState(accounts = listOf(account), defaultAccountId = account.id),
                    editing = null, onDismiss = {}, onSave = { _, _, _, _, _, _, _, _, _ -> }, onDelete = {})
            }
        }
        compose.onNodeWithContentDescription("5").performClick()
        compose.onNodeWithText("Añadir nota").performScrollTo().performClick()
        compose.onNodeWithText("Nota (opcional)").performScrollTo().performClick().performTextInput("Taxi")
        compose.waitUntil(10_000) { keyboardTop() != null }
        compose.onNodeWithContentDescription("Borrar dígito").assertDoesNotExist()
        compose.onNodeWithContentDescription("Monto").performScrollTo().performClick()
        compose.waitUntil(10_000) { keyboardTop() == null }
        compose.onNodeWithContentDescription("Borrar dígito").assertIsDisplayed()
        compose.onNodeWithContentDescription("Monto").assertTextContains("5")
        compose.onNodeWithText("Taxi").assertExists()
    }

    @Test fun savingStaysBelowPadAndUsesSelectedAccount() {
        var saved: Pair<Long, Long>? = null
        compose.setContent {
            FrancaTheme(darkTheme = false) {
                QuickAddSheet(
                    FinanceState(accounts = listOf(account), defaultAccountId = account.id),
                    editing = null, onDismiss = {},
                    onSave = { _, _, cents, id, _, _, _, _, _ -> saved = cents to id },
                    onDelete = {}
                )
            }
        }

        val field = compose.onNodeWithContentDescription("Monto")
        field.performTextInput("999999999.99")
        val pad = compose.onNodeWithContentDescription("Borrar dígito").assertIsDisplayed()
        assertTrue(keyboardTop() == null)
        field.assertIsDisplayed().assertTextContains("999999999.99")
        val save = compose.onNodeWithText("Guardar gasto").assertIsDisplayed().assertIsEnabled()
        assertTrue(save.fetchSemanticsNode().boundsInWindow.top >= pad.fetchSemanticsNode().boundsInWindow.bottom)
        val selected = compose.onNodeWithText("Desde " + account.name).assertHasClickAction()
        selected.performScrollTo().assertIsDisplayed()
        assertTrue(save.fetchSemanticsNode().boundsInWindow.top >= pad.fetchSemanticsNode().boundsInWindow.bottom)
        save.performClick()
        compose.runOnIdle { assertEquals(amount to account.id, saved) }
    }

    @Test fun failedTransferKeepsItsDraftAndCanRetry() {
        val firstAttempt = CompletableDeferred<Boolean>()
        val destination = AccountEntity(2, "Destino de prueba")
        val closed = mutableStateOf(false)
        val saved = mutableListOf<List<Any>>()
        compose.setContent {
            FrancaTheme(darkTheme = false) {
                if (!closed.value) TransferSheet(listOf(account, destination), account.id,
                    onSave = { cents, from, to, note ->
                        saved.add(listOf(cents, from, to, note))
                        if (saved.size == 1) firstAttempt.await() else true
                    }, onDismiss = { closed.value = true })
            }
        }

        compose.onNodeWithText("Cuenta de destino").performClick()
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        compose.onNode(hasText(account.name) and radio).assertDoesNotExist()
        compose.onNode(hasText(destination.name) and radio).assertIsSelected().performClick()
        val amountField = compose.onNodeWithContentDescription("Monto")
        val noteField = compose.onNodeWithText("Nota (opcional)")
        amountField.performScrollTo().performTextInput("38.50")
        noteField.performScrollTo().performTextInput("Ahorro familiar")
        val save = compose.onNodeWithText("Guardar transferencia")
        save.performClick()
        compose.onNodeWithText("Guardando…").assertIsNotEnabled()
        firstAttempt.complete(false)
        compose.onNodeWithText("No se pudo guardar. Revisa las cuentas e inténtalo de nuevo.").assertIsDisplayed()
        amountField.performScrollTo().assertTextContains("38.50")
        noteField.performScrollTo().assertTextContains("Ahorro familiar")
        save.assertIsEnabled().performClick()
        compose.waitUntil(5_000) { closed.value }
        compose.runOnIdle {
            assertEquals(List(2) { listOf(3850L, account.id, destination.id, "Ahorro familiar") }, saved)
        }
    }

    private fun SemanticsNodeInteraction.assertTextFits() {
        val results = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertFalse(results.single().hasVisualOverflow)
    }

    private fun keyboardTop(): Int? {
        var top: Int? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() }
                ?: return@runOnMainSync
            val insets = ViewCompat.getRootWindowInsets(view) ?: return@runOnMainSync
            if (insets.isVisible(WindowInsetsCompat.Type.ime())) {
                top = view.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            }
        }
        return top
    }
}
