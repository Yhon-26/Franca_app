package com.grafito.finanzas.data

import androidx.room.*
import com.grafito.finanzas.model.Money
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Personal reminders only. Neither a loan nor its repayments are ledger entries. */
@Entity(tableName = "debts")
@TypeConverters(ContributionCodec::class)
data class Debt(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val person: String,
    val receivable: Boolean,
    val principal: Long,
    val concept: String = "",
    val due: Long? = null,
    val created: Long = System.currentTimeMillis(),
    val payments: List<Contribution> = emptyList()
) {
    @get:Ignore val paid get() = payments.sumOf { it.cents }
    @get:Ignore val remaining get() = principal - paid

    fun validate() {
        require(UUID.fromString(id).toString() == id && created >= 0)
        require(person.isNotBlank() && person.length <= 64 && concept.length <= 160)
        require(principal in 1..Money.MAX_CENTS && (due == null || due in 0..365241L))
        require(payments.size <= 10000 && payments.all { it.at >= 0 && it.cents in 1..Money.MAX_CENTS })
        require(paid <= principal)
    }

    fun pay(cents: Long): Debt {
        require(cents in 1..remaining)
        return copy(payments = payments + Contribution(cents))
    }

    fun json() = JSONObject().put("id", id).put("person", person).put("receivable", receivable)
        .put("principal", principal).put("concept", concept).put("due", due).put("created", created)
        .put("payments", JSONArray(ContributionCodec().encode(payments)))

    companion object {
        fun read(o: JSONObject) = Debt(o.getString("id"), o.getString("person"), o.getBoolean("receivable"),
            o.getLong("principal"), o.getString("concept"), if (o.isNull("due")) null else o.getLong("due"),
            o.getLong("created"), ContributionCodec().decode(o.getJSONArray("payments").toString()))
    }
}
