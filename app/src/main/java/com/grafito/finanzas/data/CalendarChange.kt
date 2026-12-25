package com.grafito.finanzas.data

import java.util.UUID

enum class SeriesScope { ONE, FOLLOWING, ALL }
data class CalendarChange(
    val before: Due?,
    val after: CalendarEvent?,
    val scope: SeriesScope = SeriesScope.ONE,
    val payment: Long? = null,
    val match: TransactionEntity? = null
)

fun validateCalendar(events: List<CalendarEvent>, accounts: Set<Long>, categories: List<CategoryEntity>) {
    val byId = events.associateBy { it.id }
    require(events.size <= 100000 && byId.size == events.size)
    val slots = mutableSetOf<Pair<String, Long>>()
    val linked = mutableSetOf<Long>()
    val types = categories.associate { it.id to it.type }
    events.forEach { e ->
        e.validate()
        require(e.account in accounts)
        require(e.category == null || types[e.category] == (if (e.income) EntryType.INCOME else EntryType.EXPENSE))
        if (e.goalId == null) require(e.ids().all(linked::add))
        e.parent?.let { require((byId[it]?.interval ?: 0) > 0 && slots.add(it to e.slot)) }
    }
}

// All changes, including a newly recorded payment, commit in the same Room transaction.
internal suspend fun FinanceDao.applyCalendar(change: CalendarChange) {
    val (before, after, scope, payment, match) = change
    val events = allEvents()
    val current = before?.event
    val stored = events.find { it.id == (current ?: after)?.id }
    if (before == null) require(stored == null && after != null && after.links.isEmpty())
    else {
        require(before.source in events)
        require(stored == if (before.source == current) current else null)
        require(after == null || after.id == current?.id)
    }
    when {
        payment != null -> {
            val item = requireNotNull(current)
            require(!item.cancelled && payment > 0)
            if (item.goalId != null) {
                val goals = allGoals()
                val goal = goals.single { it.id == item.goalId }
                require(goal.accountId == item.account && !goal.paused && !goal.archived && match == null)
                val paid = goal.history.filter { it.at in item.ids() }.sumOf { it.cents.coerceAtLeast(0) }
                require(paid == before.paid && payment <= item.cents - paid)
                val balance = com.grafito.finanzas.model.FinanceMath.accountBalances(allAccounts(), allTransactions()).getValue(item.account)
                require(payment <= balance - goals.filter { it.accountId == item.account }.sumOf { it.reserved })
                val stamp = maxOf(System.currentTimeMillis(), (goal.history.maxOfOrNull { it.at } ?: 0) + 1)
                val updated = goal.copy(history = goal.history + Contribution(payment, stamp))
                updated.validate()
                saveGoal(updated)
                saveEvent(item.copy(links = (item.ids() + stamp).joinToString(",")))
                return
            }
            val type = if (item.income) EntryType.INCOME else EntryType.EXPENSE
            val paid = item.ids().mapNotNull { transaction(it) }
                .filter { it.type == type && it.accountId == item.account }.sumOf { it.amountCents }
            require(paid == before.paid && payment <= item.cents - paid)
            val id = if (match != null) {
                require(transaction(match.id) == match && match.type == type && match.accountId == item.account &&
                    match.amountCents == payment && events.none { match.id in it.ids() })
                match.id
            } else insertTransaction(TransactionEntity(type = type, amountCents = payment,
                accountId = item.account, categoryId = item.category, note = item.title))
            saveEvent(item.copy(links = (item.ids() + id).joinToString(",")))
        }
        current?.parent != null && scope != SeriesScope.ONE -> {
            val rule = events.single { it.id == current.parent }
            val following = scope == SeriesScope.FOLLOWING && current.slot > rule.day
            val overrides = events.filter { it.parent == rule.id && (!following || it.slot >= current.slot) }
            overrides.forEach { exception ->
                if (exception.links.isEmpty()) deleteEvent(exception)
                else saveEvent(exception.copy(parent = null))
            }
            if (following) saveEvent(rule.copy(untilDay = current.slot - 1)) else deleteEvent(rule)
            if (after != null) {
                val start = if (!following && after.day == current.day) rule.day else after.day
                val updated = after.copy(id = UUID.randomUUID().toString(), parent = null, day = start, slot = start,
                    interval = rule.interval, monthly = rule.monthly, lastDay = rule.lastDay, links = "", rejected = "",
                    untilDay = rule.untilDay)
                saveEvent(updated)
                // Paid exceptions keep their original slots, even after a series edit.
                overrides.filter { it.links.isNotEmpty() }.forEach { saveEvent(it.copy(parent = updated.id)) }
            }
        }
        after != null -> {
            if (current != null && current.links.isNotEmpty()) require(after.account == current.account &&
                after.goalId == current.goalId && after.income == current.income && after.links == current.links && after.interval == 0)
            saveEvent(after)
        }
        current?.parent != null -> saveEvent(current.copy(cancelled = true))
        else -> deleteEvent(requireNotNull(current))
    }
    validateCalendar(allEvents(), allAccounts().map { it.id }.toSet(), allCategories())
}
