package com.grafito.finanzas.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.grafito.finanzas.model.Money
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

@Entity(tableName = "calendar_events")
data class CalendarEvent(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val day: Long,
    val cents: Long,
    val account: Long,
    val income: Boolean = false,
    val category: Long? = null,
    val minute: Int = 540,
    val notes: String = "",
    val priority: Int = 1,
    val estimate: Boolean = false,
    val lead: Int = -1,
    val interval: Int = 0,
    val monthly: Boolean = false,
    val untilDay: Long? = null,
    val parent: String? = null,
    val slot: Long = day,
    val cancelled: Boolean = false,
    val links: String = "",
    val rejected: String = "",
    val lastDay: Boolean = false,
    val goalId: String? = null
) {
    fun ids() = links.split(',').filter { it.isNotEmpty() }.map(String::toLong)
    fun validate() {
        require(UUID.fromString(id).toString() == id && title.isNotBlank() && title.length <= 64)
        require(day in 0..365241L && slot in 0..365241L && minute in 0..1439)
        require(priority in 0..2 && lead in -1..365 && notes.length <= 160)
        require(cents in 1..Money.MAX_CENTS && interval in 0..365 && (parent == null || interval == 0))
        require(untilDay == null || untilDay in 0..365241L)
        if (goalId != null) require(!income && category == null && UUID.fromString(goalId).toString() == goalId)
        require(ids().all { it > 0 } && (interval == 0 || links.isEmpty()))
    }
    fun json() = JSONObject().put("id", id).put("title", title).put("day", day).put("cents", cents)
        .put("account", account).put("income", income).put("category", category).put("minute", minute)
        .put("notes", notes).put("priority", priority).put("estimate", estimate).put("lead", lead)
        .put("interval", interval).put("monthly", monthly).put("until", untilDay).put("parent", parent)
        .put("slot", slot).put("cancelled", cancelled).put("links", links).put("rejected", rejected).put("last", lastDay).put("goal", goalId)

    companion object {
        fun read(o: JSONObject) = CalendarEvent(o.getString("id"), o.getString("title"), o.getLong("day"),
            o.getLong("cents"), o.getLong("account"), o.getBoolean("income"),
            if (o.isNull("category")) null else o.getLong("category"), o.getInt("minute"), o.getString("notes"),
            o.getInt("priority"), o.getBoolean("estimate"), o.getInt("lead"), o.getInt("interval"), o.getBoolean("monthly"),
            if (o.isNull("until")) null else o.getLong("until"), if (o.isNull("parent")) null else o.getString("parent"),
            o.getLong("slot"), o.getBoolean("cancelled"), o.getString("links"), o.getString("rejected"), o.getBoolean("last"), if (o.isNull("goal")) null else o.getString("goal"))
    }
}

data class Due(val source: CalendarEvent, val event: CalendarEvent, val paid: Long) {
    val left get() = if (event.cancelled) 0L else (event.cents - paid).coerceAtLeast(0)
    fun status(today: Long) = when {
        event.cancelled -> "Cancelado"
        left == 0L && event.goalId != null -> "Ahorrado"
        left == 0L -> if (event.income) "Recibido" else "Pagado"
        paid > 0 -> "Pago parcial"
        event.day < today -> "Vencido"
        event.day > event.slot -> "Pospuesto"
        event.day <= today + 3 -> "Próximo"
        else -> "Programado"
    }
}

fun occurrences(events: List<CalendarEvent>, ledger: Map<Long, TransactionEntity>, from: Long, to: Long, goals: List<Goal> = emptyList()): List<Due> {
    val exceptions = events.filter { it.parent != null }.map { it.parent to it.slot }.toSet()
    val result = mutableListOf<Due>()
    val pausedGoals = goals.filter { it.paused || it.archived }.map { it.id }.toSet()
    for (rule in events) {
        if (rule.goalId in pausedGoals) continue
        if (rule.interval == 0) {
            if (rule.day in from..to) {
                val paid = if (rule.goalId != null) {
                    val times = rule.ids().toSet()
                    goals.find { it.id == rule.goalId }?.history.orEmpty().filter { it.at in times }.sumOf { it.cents.coerceAtLeast(0) }
                } else rule.ids().mapNotNull(ledger::get).filter {
                    it.accountId == rule.account && it.type == (if (rule.income) EntryType.INCOME else EntryType.EXPENSE)
                }.sumOf { it.amountCents }
                result.add(Due(rule, rule, paid))
            }
            continue
        }
        val origin = LocalDate.ofEpochDay(rule.day)
        val distance = if (rule.monthly) ChronoUnit.MONTHS.between(origin.withDayOfMonth(1),
            LocalDate.ofEpochDay(from).withDayOfMonth(1)) else from - rule.day
        var n = distance.coerceAtLeast(0) / rule.interval
        while (true) {
            val step = n++ * rule.interval
            val date = if (rule.monthly) origin.plusMonths(step).let {
                if (rule.lastDay) it.withDayOfMonth(it.lengthOfMonth()) else it
            } else origin.plusDays(step)
            val slot = date.toEpochDay()
            if (slot > minOf(to, rule.untilDay ?: to)) break
            if (slot >= from && (rule.id to slot) !in exceptions) {
                val instance = rule.copy(id = UUID.nameUUIDFromBytes("${rule.id}/$slot".toByteArray()).toString(),
                    parent = rule.id, day = slot, slot = slot, interval = 0, untilDay = null)
                result.add(Due(rule, instance, 0))
            }
        }
    }
    return result.sortedWith(compareBy<Due> { it.event.day }.thenBy { it.event.minute }.thenByDescending { it.event.priority })
}
