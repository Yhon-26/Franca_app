package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import java.time.*
import java.time.format.DateTimeFormatter

internal data class FinanceAnswer(
    val title: String, val value: String, val detail: String,
    val entries: List<TransactionEntity> = emptyList()
)

internal object FrancaQuestions {
    private val punctuation = Regex("[^\\p{L}\\d]+")
    private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val periods = listOf("anteayer", "ayer", "hoy", "esta semana", "semana pasada", "este mes",
        "mes pasado", "mes anterior", "este ano", "ano pasado", "todo el historial", "todos mis", "todo el tiempo")
    private val unsupportedDate = Regex("""\b(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre|lunes|martes|miercoles|jueves|viernes|sabado|domingo|ultimos|ultimas|manana|\d+)\b""")
    // Unknown qualifiers must not silently turn a filtered question into a global sum.
    private val vocabulary = """
        cuanto cuantos cuantas cual cuales que como donde quien por favor dime muestrame muestra ver quiero saber
        de del el mi mis la las los un una al todo todos toda todas en a con por y para le lo me he se es hay fue
        este esta hoy ayer anteayer mes semana ano anterior pasado pasada tiempo historial hasta fin final desde inicio
        gastos gasto gaste gastando gastado pagos pago pague pagado dinero soles total acumulado movimientos lista
        ingresos ingreso recibi recibido gane ganado cobre pagaron mas mayor demasiado estoy destino destinatario destinatarios
        yape yapeado yapee yapearon plin plineado plinee plinearon puedo gastar queda disponible presupuesto alcanza
        saldo tengo cuenta cuentas actual mensual diario categoria categorias registrado registrados llevo va van
    """.trimIndent().split(Regex("\\s+")).toSet()

    private fun help(detail: String = "Prueba con una categoría, una cuenta y un periodo. Por ejemplo, ¿cuánto gasté en transporte este mes?") =
        FinanceAnswer("Consulta local", "Necesito más detalle", detail)

    fun answer(question: String, data: FinanceState, budget: SmartBudget?,
               today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): FinanceAnswer {
        val text = punctuation.replace(categoryNameKey(question), " ").trim()
        fun has(vararg phrases: String) = phrases.any { " $it " in " $text " }
        if (text.isEmpty() || unsupportedDate.containsMatchIn(text) ||
            has("registra", "guarda", "agrega", "elimina", "borra", "transfiere", "paga", "sin contar", "excepto", "menos", "no")) return help()
        val requested = periods.filter { has(it) && it != "todos mis" }
        if (requested.size > 1) return help("Consulta un periodo a la vez.")
        val recipient = has("a quien", "destinatario", "destinatarios")
        val ranking = has("demasiado", "en que", "donde gasto mas", "mayor gasto", "mas gasto", "gasto mas", "gaste mas", "gastando mas")
        val income = has("ingresos", "ingreso", "recibi", "recibido", "gane", "ganado", "cobre", "me pagaron", "me yapearon", "me plinearon")
        val expense = has("gaste", "gastado", "gastos", "gasto", "pagos", "pague", "pagado", "yapee", "yapeado", "plinee", "plineado", "gastando")
        val spending = has("puedo gastar", "me queda", "disponible", "presupuesto", "me alcanza")
        val balance = has("saldo", "cuanto tengo", "cuanto dinero tengo")
        if (income && expense || has("transferencias", "transferi", "deudas", "prestamos")) return help()
        val accounts = data.accounts.filter { has(categoryNameKey(it.name)) }.toMutableSet()
        for ((provider, words) in listOf("Yape" to listOf("yape", "yapee", "yapeado", "yapearon"),
            "Plin" to listOf("plin", "plinee", "plineado", "plinearon"))) {
            if (words.any { has(it) }) accounts += VoiceCategory.account(provider, data.accounts)
                ?: return help("No encuentro una cuenta única de $provider.")
        }
        if (accounts.size > 1) return help("Consulta una sola cuenta por pregunta.")
        val account = accounts.singleOrNull()
        val type = if (income) EntryType.INCOME else EntryType.EXPENSE
        val category = when (val intent = VoiceCategory.queryCategory(text, data.categories.filter { it.type == type })) {
            is VoiceIntent.Record -> intent.category
            VoiceIntent.Ambiguous -> return help("Encontré varias categorías. Pregunta por una a la vez.")
            else -> null
        }
        val filters = buildList {
            account?.let { add(categoryNameKey(it.name)) }
            category?.let { addAll(VoiceCategory.queryTerms(it)) }
        }
        var rest = " $text "
        for (term in filters.sortedByDescending { it.length }) rest = rest.replace(" $term ", " ")
        if (rest.split(' ').any { it.isNotBlank() && it !in vocabulary })
            return help("No reconocí todo el filtro. Prueba con el nombre de una cuenta o categoría y un periodo.")
        if (spending || balance) {
            if (category != null || requested.any { it != "hoy" && it != "este mes" } || income || expense)
                return help("Puedo consultar el saldo actual o el presupuesto disponible para hoy y para fin de mes.")
            if (balance && !spending) {
                val amount = if (account == null) data.balances.values.sum() else data.balances[account.id] ?: 0L
                return FinanceAnswer(account?.name ?: "Todas las cuentas", Money.format(amount), "Saldo actual, incluido el dinero reservado en metas.")
            }
            if (account != null) return help("El presupuesto se calcula sobre todas tus cuentas.")
            val free = data.available.coerceAtLeast(0)
            val remaining = budget?.takeIf { it.today == today }?.remaining
                ?: return FinanceAnswer("Presupuesto mensual", "Sin presupuesto", "Tienes " + Money.format(free) +
                    " sin reservar. Configura un presupuesto en Reportes para calcular tu límite.")
            val daily = budget.availableToday(free) ?: 0L
            val month = minOf(remaining, free)
            return FinanceAnswer(if (has("hoy")) "Disponible hoy" else "Hasta fin de mes",
                Money.format(if (has("hoy")) daily else month),
                (if (has("hoy")) "Hasta fin de mes, " + Money.format(month) else "Para hoy, " + Money.format(daily)) +
                    ". Respeta tu presupuesto y excluye lo reservado en metas.")
        }
        val list = has("movimientos") && category != null
        if (!expense && !income && !ranking && !list && !recipient && category == null) return help()
        val period = requested.singleOrNull() ?: if (has("todos mis") || recipient) "todo el historial" else "este mes"
        val start = when (period) {
            "hoy" -> today
            "ayer" -> today.minusDays(1)
            "anteayer" -> today.minusDays(2)
            "esta semana" -> today.weekStart()
            "semana pasada" -> today.weekStart().minusWeeks(1)
            "mes pasado", "mes anterior" -> today.withDayOfMonth(1).minusMonths(1)
            "este ano" -> today.withDayOfYear(1)
            "ano pasado" -> today.withDayOfYear(1).minusYears(1)
            "todo el historial", "todo el tiempo" -> null
            else -> today.withDayOfMonth(1)
        }
        val end = when (period) {
            "ayer", "anteayer" -> requireNotNull(start)
            "semana pasada" -> today.weekStart().minusDays(1)
            "mes pasado", "mes anterior" -> today.withDayOfMonth(1).minusDays(1)
            "ano pasado" -> today.withDayOfYear(1).minusDays(1)
            else -> today
        }
        val from = start?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: Long.MIN_VALUE
        val endExclusive = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val range = when (start) {
            null -> "Todo el historial"
            end -> end.format(dayFormat)
            else -> start.format(dayFormat) + " – " + end.format(dayFormat)
        }
        val scope = listOfNotNull(account?.name, range).joinToString(" · ")
        val all = data.transactions.filter { it.type == type && it.occurredAt in from until endExclusive &&
            (account == null || it.accountId == account.id) && (category == null || it.categoryId == category.id) }
            .sortedByDescending { it.occurredAt }
        if (recipient) {
            if (income || !has("mas", "mayor")) return help("Prueba con ¿a quién le he yapeado más dinero?")
            val known = all.filter { !it.recipientKey.isNullOrBlank() }
            val groups = known.groupBy { it.recipientKey }
            val top = groups.values.maxByOrNull { group -> group.sumOf { it.amountCents } }
                ?: return FinanceAnswer(scope, "Sin destinatarios", "No hay pagos con identificador de destinatario en este periodo.")
            val count = if (top.size == 1) "1 pago" else "${top.size} pagos"
            val merchant = top.firstNotNullOfOrNull { RecipientHistory.visibleMerchant(it.note, it.recipientKey) }
            return FinanceAnswer(merchant ?: "Destinatario sin nombre visible", Money.format(top.sumOf { it.amountCents }),
                "$scope · $count. Pagos con identificador en la comparación, ${known.size} de ${all.size}.", top)
        }
        if (ranking && !income && category == null) {
            if (has("demasiado") && period == "este mes" && account == null) {
                val alert = budget?.takeIf { it.today == today }?.alerts?.maxByOrNull { it.excess }
                if (alert != null) return FinanceAnswer(alert.name, Money.format(alert.spent),
                    Money.format(alert.excess) + " por encima del promedio de los mismos días en ${alert.months} meses anteriores.",
                    all.filter { it.categoryId == alert.category })
            }
            val top = all.groupBy { it.categoryId }.values.maxByOrNull { group -> group.sumOf { it.amountCents } }
            if (top != null) {
                val name = data.categories.find { it.id == top.first().categoryId }?.name ?: "Sin categoría"
                return FinanceAnswer(name, Money.format(top.sumOf { it.amountCents }), "$scope · Mayor gasto por categoría." +
                    if (has("demasiado")) " El importe por sí solo no indica un exceso." else "", top)
            }
        }
        val label = if (income) "Ingresos" else "Gastos"
        return FinanceAnswer(listOfNotNull(label, category?.name, account?.name).joinToString(" · "),
            Money.format(all.sumOf { it.amountCents }), "$range · " + when (all.size) {
                0 -> "Sin movimientos"
                1 -> "1 movimiento"
                else -> "${all.size} movimientos"
            }, all)
    }
}
