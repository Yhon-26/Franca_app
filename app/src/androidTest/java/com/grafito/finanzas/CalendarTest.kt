package com.grafito.finanzas

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.*

class CalendarTest {
    private val ui = createAndroidComposeRule<MainActivity>()
    private val fixture = object : org.junit.rules.ExternalResource() {
        override fun before() = runBlocking {
            val preferences = UserPreferences(app)
            preferences.setOpenQuick(false)
            preferences.setDarkAppearance(false)
            preferences.setHomeLayout(HomeLayout().moved(HomeSection.CALENDAR, -4))
        }
        override fun after() = runBlocking { UserPreferences(app).setHomeLayout(HomeLayout()) }
    }
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(fixture).around(ui)
    private val app get() = ApplicationProvider.getApplicationContext<Application>().also {
        check(it.packageName == "com.grafito.finanzas.validation")
    }
    private val repo get() = FinanceDatabase.get(app).repository
    private val today = LocalDate.now()
    private fun waitFor(label: String) {
        ui.waitUntil(15000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun tap(label: String) {
        waitFor(label)
        val node = ui.onAllNodesWithText(label).onLast()
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }
    private fun capture(name: String) {
        ui.waitForIdle()
        android.os.SystemClock.sleep(400)
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val scaled = Bitmap.createScaledBitmap(shot, 390, shot.height * 390 / shot.width, true)
        File(app.getExternalFilesDir(null), "cal-$name.png").outputStream().use {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    private fun seed(vararg events: CalendarEvent) = runBlocking {
        repo.restore(BackupSnapshot(listOf(AccountEntity(1, "Efectivo", 250000)), emptyList(),
            emptyList(), emptyList(), 1, events = events.toList()))
    }
    private fun sample() = CalendarEvent(title = "Internet", day = today.toEpochDay(), cents = 8990, account = 1)

    @Test fun scheduling() {
        seed()
        tap("Calendario financiero")
        tap("Programar")
        ui.onNodeWithText("Concepto").performTextInput("Internet")
        tap("Importe previsto")
        ui.waitUntil(10000) { ui.onNodeWithContentDescription("Monto").isDisplayed() }
        ui.onNodeWithContentDescription("Monto").performTextReplacement("89.90")
        tap("Aplicar importe")
        capture("evento")
        tap("Guardar evento")
        waitFor("Internet")
        assertTrue(runBlocking { repo.snapshot().transactions.isEmpty() })
        tap("Internet")
        tap("Importe a confirmar")
        ui.waitUntil(10000) { ui.onNodeWithContentDescription("Monto").isDisplayed() }
        ui.onNodeWithContentDescription("Monto").performTextReplacement("40")
        tap("Aplicar importe")
        tap("Registrar pago")
        tap("Confirmar")
        waitFor("Restante · S/ 49.90")
        capture("parcial")
        assertEquals(4000L, runBlocking { repo.snapshot().transactions.single().amountCents })
    }
    @Test fun recurrence() {
        val origin = LocalDate.of(2028, 1, 31)
        val rule = sample().copy(day = origin.toEpochDay(), monthly = true, interval = 1)
        seed(rule)
        fun series() = occurrences(runBlocking { repo.snapshot().events }, emptyMap(), rule.day, origin.plusMonths(3).toEpochDay())
        assertEquals(listOf(31,29,31,30), series().map { LocalDate.ofEpochDay(it.event.day).dayOfMonth })
        val feb = series()[1]
        runBlocking { repo.calendar(CalendarChange(feb, feb.event.copy(cents = 100))) }
        assertEquals(listOf(8990L,100L,8990L,8990L), series().map { it.event.cents })
        val march = series()[2]
        runBlocking { repo.calendar(CalendarChange(march, march.event.copy(cents = 8000), SeriesScope.FOLLOWING)) }
        assertEquals(listOf(8990L,100L,8000L,8000L), series().map { it.event.cents })
        seed()
        tap("Calendario financiero")
        tap("Programar")
        tap("Sueldo")
        tap("Importe previsto")
        ui.waitUntil(10000) { ui.onNodeWithContentDescription("Monto").isDisplayed() }
        ui.onNodeWithContentDescription("Monto").performTextReplacement("3500")
        tap("Aplicar importe")
        tap("Guardar evento")
        waitFor("Sueldo")
        ui.onNodeWithContentDescription("Siguiente").performClick()
        ui.waitForIdle()
        capture("serie")
        assertEquals(1, runBlocking { repo.snapshot().events.single().interval })
    }
    @Test fun projection() {
        val events = listOf("Sueldo" to 350000L, "Alquiler" to 90000L, "Servicios" to 25000L, "Suscripciones" to 10000L)
            .map { (name, amount) -> sample().copy(title = name, cents = amount, income = name == "Sueldo") }
        seed(*events.toTypedArray())
        runBlocking {
            assertNull(repo.changeGoal(null, Goal(accountId = 1, name = "Viaje", target = 200000, history = listOf(Contribution(80000)))))
        }
        tap("Calendario financiero")
        tap("Saldo")
        waitFor("S/ 3,950.00")
        capture("saldo")
        assertTrue(runBlocking { repo.snapshot().transactions.isEmpty() })
    }
    @Test fun reminders() {
        if (android.os.Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(app.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        val event = sample().copy(lead = 0, minute = 0)
        seed(event)
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        fun reminders() = manager.activeNotifications.filter { it.tag?.startsWith(event.id) == true }
        runBlocking {
            repeat(2) { com.grafito.finanzas.notifications.CalendarWorker.deliver(app, LocalDateTime.now()) }
        }
        ui.waitUntil(6000) { reminders().isNotEmpty() }
        val notice = reminders().single().notification
        assertEquals(3, notice.actions.size)
        notice.contentIntent.send()
        waitFor("Detalle del evento")
        capture("aviso")
        assertTrue(runBlocking { repo.snapshot().transactions.isEmpty() })
    }
    @Test fun reconcile() {
        val event = sample()
        seed(event)
        val movement = runBlocking { requireNotNull(repo.addEntry(EntryType.EXPENSE, 8990, 1, null, "Internet Movistar")) }
        tap("Calendario financiero")
        tap("Internet")
        waitFor("Vincular")
        capture("coincidencia")
        tap("Vincular")
        tap("Confirmar")
        waitFor("Restante · S/ 0.00")
        fun due(): Due {
            val snapshot = runBlocking { repo.snapshot() }
            return occurrences(snapshot.events, snapshot.transactions.associateBy { it.id }, event.day, event.day).single()
        }
        assertEquals(0L, due().left)
        runBlocking {
            assertEquals(1, repo.snapshot().transactions.size)
            repo.deleteEntry(movement)
            assertEquals(8990L, due().left)
            repo.restoreEntry(movement)
            assertEquals(0L, due().left)
            repo.addEntry(EntryType.EXPENSE, 4000, 1, null, "Internet", existing = movement)
            assertEquals(4990L, due().left)
        }
    }
    @Test fun upcoming() {
        seed(sample().copy(day = today.plusDays(1).toEpochDay()),
            sample().copy(title = "Sueldo", income = true, cents = 350000, day = today.plusDays(3).toEpochDay()))
        val prefs = UserPreferences(app)
        try {
            runBlocking { prefs.setHomeLayout(HomeLayout().moved(HomeSection.CALENDAR, -4)) }
            waitFor("Próximos 7 días · S/ 89.90")
            capture("inicio")
            tap("Mañana")
            waitFor("Detalle del evento")
        } finally {
            runBlocking { prefs.setHomeLayout(HomeLayout()) }
        }
    }
    @Test fun intelligence() {
        seed()
        runBlocking {
            val rows = (0..5).map { i ->
                TransactionEntity(i + 1L, EntryType.EXPENSE, if (i == 0) 11800 else 10000, 1,
                    note = "Luz", occurredAt = today.minusMonths(i.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
            }
            repo.restore(repo.snapshot().copy(transactions = rows))
        }
        tap("Calendario financiero")
        ui.onNodeWithContentDescription("Sugerencias").performClick()
        waitFor("Revisar propuesta")
        ui.onNodeWithText("Luz subió 18 %", substring = true).assertExists()
        capture("analisis")
        tap("Revisar propuesta")
        tap("Guardar evento")
        // Let the Compose clock drive the save before acquiring the repository mutex.
        ui.waitUntil(15_000) {
            ui.onAllNodesWithText("Guardar evento").fetchSemanticsNodes().isEmpty()
        }
        val saved = runBlocking { kotlinx.coroutines.withTimeout(10_000) { repo.snapshot().events.single() } }
        assertEquals("Luz", saved.title)
        assertTrue(saved.monthly)
    }
    @Test fun voice() {
        val data = FinanceState(defaultAccountId = 1, events = listOf(sample()))
        fun say(text: String) = requireNotNull(calendarPhrase(text, data, today))
        val rental = requireNotNull(say("Programa el alquiler de 900 soles cada mes").draft)
        assertEquals(90000L, rental.cents)
        assertTrue(rental.monthly)
        assertEquals("Alquiler", rental.title)
        assertEquals(7, say("Todos los viernes pago 50 soles de transporte").draft?.interval)
        assertEquals(true, say("El último día del mes recibo mi sueldo de 3500 soles").draft?.lastDay)
        assertEquals(0L, say("Recuérdame pagar el internet el día 15").draft?.cents)
        assertEquals(today.plusDays(1).toEpochDay(), say("Pospón Internet hasta mañana").draft?.day)
        assertTrue(say("¿Cuánto tengo que pagar esta semana?").message.contains("89.90"))
        assertTrue(say("¿Cuánto dinero tendré el próximo viernes?").message.contains("Disponible"))
        assertTrue(say("¿Cuáles son mis próximas suscripciones?").message.contains("Pendiente"))
        seed(rental)
        tap("Calendario financiero")
        ui.onNodeWithContentDescription("Dictar evento o consulta").assertIsDisplayed()
        capture("voz")
    }
    @Test fun savingsAndBackup() {
        val goal = Goal(accountId = 1, name = "Viaje", target = 200000)
        val event = sample().copy(goalId = goal.id, title = "Ahorro · Viaje", cents = 20000)
        seed()
        runBlocking {
            val old = repo.snapshot()
            repo.restore(old.copy(goals = listOf(goal), events = listOf(event)))
        }
        tap("Calendario financiero")
        tap("Ahorro · Viaje")
        tap("Confirmar aporte")
        tap("Confirmar")
        waitFor("Restante · S/ 0.00")
        capture("ahorro")
        runBlocking {
            val saved = repo.snapshot()
            assertEquals(20000L, saved.goals.single().reserved)
            assertTrue(saved.transactions.isEmpty())
            val password = "calendar-demo-local".toCharArray()
            val copy = BackupCipher.encrypt(saved.encode(), password)
            repo.restore(saved.copy(events = emptyList(), goals = emptyList()))
            repo.restore(BackupSnapshot.decode(BackupCipher.decrypt(copy, password)))
            val restored = repo.snapshot()
            assertEquals(saved.events, restored.events)
            assertEquals(0L, occurrences(restored.events, emptyMap(), event.day, event.day, restored.goals).single().left)
        }
    }

    @Test fun largeHistory() {
        val prefs = UserPreferences(app)
        seed()
        val rows = List(10001) { i ->
            TransactionEntity(i + 1L, EntryType.EXPENSE, 10, 1, note = "Prueba $i",
                occurredAt = today.minusDays(i % 180L).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
        }
        try {
            runBlocking {
                val old = repo.snapshot()
                repo.restore(old.copy(transactions = rows, accounts = old.accounts + AccountEntity(2, "Banco", 50000),
                    events = listOf(sample(), sample().copy(title = "Alquiler", account = 2, cents = 90000))))
                prefs.setDarkAppearance(true)
                prefs.setHomeLayout(HomeLayout().moved(HomeSection.CALENDAR, -4))
            }
            ui.activityRule.scenario.recreate()
            tap("Calendario financiero")
            tap("Agenda")
            waitFor("Semana")
            capture("oscuro")
            tap("Mes")
            ui.onNodeWithContentDescription("Siguiente").performClick()
            assertEquals(10001, runBlocking { repo.snapshot().transactions.size })
        } finally {
            runBlocking {
                prefs.setDarkAppearance(false)
                prefs.setHomeLayout(HomeLayout())
            }
        }
    }
    @Test fun obligations() {
        val bills = listOf("Alquiler" to 90000L, "Internet" to 8990L, "Electricidad" to 12550L,
            "Agua" to 4500L, "Telefonía" to 3990L, "Netflix" to 4490L, "Spotify" to 2090L,
            "Transporte" to 5000L, "Alimentación" to 50000L)
        val events = bills.map { (name, amount) ->
            sample().copy(title = name, cents = amount, interval = if (name == "Transporte") 7 else 1, monthly = name != "Transporte")
        } + listOf(sample().copy(title = "Sueldo", income = true, cents = 350000, interval = 1, monthly = true),
            sample().copy(title = "Extra", income = true, cents = 45000, interval = 15))
        val goals = listOf(Goal(accountId = 1, name = "Viaje", target = 200000),
            Goal(accountId = 1, name = "Emergencias", target = 500000))
        val contributions = goals.mapIndexed { i, g ->
            sample().copy(goalId = g.id, title = g.name, cents = 20000L + i * 10000L, interval = 1, monthly = true)
        }
        seed()
        runBlocking { repo.restore(repo.snapshot().copy(goals = goals, events = events + contributions)) }
        val before = runBlocking { repo.snapshot() }
        val due = occurrences(before.events, emptyMap(), today.toEpochDay(), today.toEpochDay(), goals)
        assertEquals(13, due.size)
        val first = due.first { it.event.title == "Internet" }
        runBlocking {
            val charge = CalendarChange(first, first.event, payment = first.left)
            repo.calendar(charge)
            assertTrue(runCatching { repo.calendar(charge) }.isFailure)
            assertEquals(1, repo.snapshot().transactions.size)
        }
        val overdue = sample().copy(day = today.minusDays(2).toEpochDay(), cents = 260000)
        val latePay = overdue.copy(id = java.util.UUID.randomUUID().toString(), income = true)
        val forecast = forecast(FinanceState(balances = mapOf(1L to 250000L), events = listOf(overdue, latePay)), today, YearMonth.from(today))
        assertEquals(-10000L, forecast.days.values.last())
        assertEquals(today.toEpochDay(), forecast.risk)
        tap("Calendario financiero")
        tap("Saldo")
        capture("escenario")
    }
    @Test fun visual() {
        tap("Calendario financiero")
        waitFor("Semana")
        capture("mes")
        tap("Semana")
        ui.onNodeWithContentDescription("Anterior").performClick()
        capture("semana")
        tap("Hoy")
        tap("Agenda")
        capture("agenda")
        tap("Mes")
        ui.onNodeWithText("Registrar el ", substring = true).performClick()
        ui.waitUntil(10000) { ui.onNodeWithContentDescription("Monto").isDisplayed() }
    }
}
