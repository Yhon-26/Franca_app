package com.grafito.finanzas.data

import androidx.room.*
import com.grafito.finanzas.model.Money
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

data class Contribution(val cents: Long, val at: Long = System.currentTimeMillis())

@Entity(tableName = "savings", foreignKeys = [
    ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.RESTRICT)
], indices = [Index("accountId")])
@TypeConverters(ContributionCodec::class)
data class Goal(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val accountId: Long,
    val name: String,
    val target: Long,
    val icon: String = "🎯",
    val color: Int = 0,
    val priority: Int = 1,
    val deadline: Long? = null,
    val featured: Boolean = true,
    val paused: Boolean = false,
    val archived: Boolean = false,
    val reminder: Boolean = false,
    val created: Long = LocalDate.now().toEpochDay(),
    val history: List<Contribution> = emptyList()
) {
    @get:Ignore val saved get() = history.sumOf { it.cents }
    @get:Ignore val reserved get() = if (archived) 0L else saved

    fun validate() {
        require(UUID.fromString(id).toString() == id && name.isNotBlank() && name.length <= 40)
        require(target in 1..Money.MAX_CENTS && color in 0..3 && priority in 0..2 && icon.length in 1..12)
        require(created in 0..365241L && (deadline == null || deadline in 0..365241L))
        require(history.size <= 100000)
        var total = 0L
        history.forEach {
            require(it.at >= 0 && it.cents != 0L && it.cents in -Money.MAX_CENTS..Money.MAX_CENTS)
            total += it.cents
            require(total >= 0)
        }
        require(total <= target && (!archived || total == target))
    }

    fun json() = JSONObject().put("id", id).put("account", accountId).put("name", name)
        .put("target", target).put("icon", icon).put("color", color).put("priority", priority)
        .put("deadline", deadline).put("featured", featured).put("paused", paused)
        .put("archived", archived).put("reminder", reminder).put("created", created)
        .put("history", JSONArray(ContributionCodec().encode(history)))

    companion object {
        fun read(o: JSONObject) = Goal(o.getString("id"), o.getLong("account"), o.getString("name"),
            o.getLong("target"), o.getString("icon"), o.getInt("color"), o.getInt("priority"),
            if (o.isNull("deadline")) null else o.getLong("deadline"), o.getBoolean("featured"),
            o.getBoolean("paused"), o.getBoolean("archived"), o.getBoolean("reminder"),
            o.getLong("created"), ContributionCodec().decode(o.getJSONArray("history").toString()))
    }
}

class ContributionCodec {
    @TypeConverter fun encode(items: List<Contribution>): String = JSONArray().apply {
        items.forEach { put(JSONArray().put(it.cents).put(it.at)) }
    }.toString()

    @TypeConverter fun decode(value: String): List<Contribution> {
        val array = JSONArray(value)
        return List(array.length()) {
            val row = array.getJSONArray(it)
            Contribution(row.getLong(0), row.getLong(1))
        }
    }
}
