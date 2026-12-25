package com.grafito.finanzas.model

internal enum class HomeSection { BUDGET, SHORTCUTS, RECENT, GOALS, CALENDAR, DEBTS, SETUP }

internal data class HomeLayout(
    val order: List<HomeSection> = HomeSection.entries,
    val hidden: Set<HomeSection> = emptySet(),
    val recentCount: Int = 5,
    val compact: Boolean = false
) {
    fun moved(section: HomeSection, delta: Int): HomeLayout {
        val from = order.indexOf(section)
        val to = from + delta
        if (from < 0 || to !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun toggle(section: HomeSection) = copy(
        hidden = if (section in hidden) hidden - section else hidden + section
    )

    fun encode() = listOf(order.joinToString(","), hidden.joinToString(","), recentCount, compact).joinToString("|")

    companion object {
        val counts = listOf(3, 5, 10)
        fun decode(raw: String?): HomeLayout {
            val fields = raw?.split('|') ?: return HomeLayout()
            fun sections(index: Int) = fields.getOrNull(index).orEmpty().split(',').mapNotNull { token ->
                HomeSection.entries.find { it.name == token }
            }
            return HomeLayout(
                order = (sections(0) + HomeSection.entries).distinct(),
                hidden = sections(1).toSet(),
                recentCount = fields.getOrNull(2)?.toIntOrNull()?.takeIf { it in counts } ?: 5,
                compact = fields.getOrNull(3) == "true"
            )
        }
    }
}
