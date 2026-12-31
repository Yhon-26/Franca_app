package com.grafito.finanzas.model

import com.grafito.finanzas.data.*
import java.time.LocalDate

internal sealed interface VoiceCommand {
    data class PairOfExpenses(val rows: List<SpokenMovement>) : VoiceCommand
    data class Correction(val original: TransactionEntity, val cents: Long) : VoiceCommand
    data class Saving(val goal: Goal, val cents: Long) : VoiceCommand
    data class Reminder(val event: CalendarEvent) : VoiceCommand
    data class Balance(val name: String, val cents: Long) : VoiceCommand
    data class Guidance(val message: String) : VoiceCommand
}

internal object VoiceCommands {
    private val correction = Regex("""(?:corrige|cambia|modifica|ajusta) (?:mi |el )?ultimo gasto (?:a|por|en) (.+)""")
    private val saving = Regex("""(?:ahorra|ahorrar|aporta|reserva|guarda) (.+?) (?:para|en|a) (?:la |mi )?(?:meta (?:de )?)?(.+)""")
    private val question = Regex("""(?:cuanto (?:dinero )?tengo|(?:cual es |dime )?(?:mi |el )?saldo)(?: (?:en |de )?(?:mi )?(?:cuenta )?(.+))?""")
    private val invalid = VoiceCommand.Guidance("Prueba con un importe en soles y una sola instrucción.")
    private val dates = Regex("""\b(ayer|hoy|anteayer|lunes|martes|miercoles|jueves|viernes|sabado|domingo)\b""")

    // null delegates a regular movement to the existing editable registration form.
    fun parse(phrase: String, data: FinanceState, account: Long? = null, today: LocalDate = LocalDate.now()): VoiceCommand? {
        val text = categoryNameKey(phrase).trim('¿', '?', '.', '¡', '!', ' ').removeSuffix(" por favor")
        if (text.length !in 1..180 || '-' in text || '$' in text) return invalid
        val verb = text.substringBefore(' ')
        if (verb in listOf("corrige", "cambia", "modifica", "ajusta")) {
            val amount = correction.matchEntire(text)?.groupValues?.get(1)?.let(ManualVoice::savingsAmount)
                ?: return invalid
            val last = data.lastExpense ?: data.transactions.asSequence().filter { it.type == EntryType.EXPENSE }
                .maxWithOrNull(compareBy<TransactionEntity> { it.occurredAt }.thenBy { it.id })
                ?: return VoiceCommand.Guidance("Todavía no hay gastos para corregir.")
            if (last.amountCents == amount) return VoiceCommand.Guidance("El último gasto ya tiene ese importe.")
            return VoiceCommand.Correction(last, amount)
        }
        if (verb in listOf("ahorra", "ahorrar", "aporta", "reserva", "guarda")) {
            val match = saving.matchEntire(text) ?: return invalid
            val amount = ManualVoice.savingsAmount(match.groupValues[1]) ?: return invalid
            val name = match.groupValues[2]
            val active = data.goals.filterNot { it.archived || it.paused || it.saved >= it.target }
            val goal = active.singleOrNull { categoryNameKey(it.name) == name }
                ?: active.singleOrNull { " $name " in " ${categoryNameKey(it.name)} " }
                ?: return VoiceCommand.Guidance("Indica el nombre completo de una sola meta activa.")
            if (amount > goal.target - goal.saved) return VoiceCommand.Guidance(
                "Para completar ${goal.name} faltan ${Money.format(goal.target - goal.saved)}.")
            return VoiceCommand.Saving(goal, amount)
        }
        if (verb in listOf("recuerdame", "programa", "programar")) {
            val draft = calendarPhrase(text, data, today)?.draft ?: return invalid
            return VoiceCommand.Reminder(draft.copy(lead = 0))
        }
        if (verb in listOf("cuanto", "saldo", "cual", "dime") || text.startsWith("mi saldo")) {
            val match = question.matchEntire(text) ?: return VoiceCommand.Guidance(
                "Pregunta «¿Cuánto tengo en Yape?» o usa Franca Inteligente para otras consultas.")
            val name = match.groupValues[1]
            if (name.isBlank() || name == "total") return VoiceCommand.Balance("Saldo total", data.balances.values.sum())
            val target = data.accounts.singleOrNull { categoryNameKey(it.name) == name }
                ?: when (name) {
                    "plin", "interbank" -> VoiceCategory.account("Plin", data.accounts)
                    else -> null
                } ?: return VoiceCommand.Guidance("No encuentro una cuenta única con ese nombre.")
            return VoiceCommand.Balance(target.name, data.balances[target.id] ?: return invalid)
        }
        if (" y " !in text || ManualVoice.parse(phrase, data, today) != null) return null
        val options = Regex(" y ").findAll(text).mapNotNull { separator ->
            val left = text.substring(0, separator.range.first)
            val right = text.substring(separator.range.last + 1)
            val first = ManualVoice.parse(left, data, today) ?: return@mapNotNull null
            val second = ManualVoice.parse(right, data, today) ?: return@mapNotNull null
            if (listOf(first, second).any { it.type != EntryType.EXPENSE || it.concept.isBlank() }) return@mapNotNull null
            val fallback = account ?: data.defaultAccountId ?: data.accounts.firstOrNull()?.id ?: return@mapNotNull null
            VoiceCommand.PairOfExpenses(listOf(
                first.copy(account = first.account ?: fallback),
                second.copy(account = second.account ?: fallback,
                    day = if (dates.containsMatchIn(right)) second.day else first.day)
            ))
        }.toList()
        return options.singleOrNull() ?: VoiceCommand.Guidance(
            "Para dos gastos, indica el importe y el concepto de cada uno. Por ejemplo, «Gasté 15 en almuerzo y 3 en pasaje».")
    }
}
