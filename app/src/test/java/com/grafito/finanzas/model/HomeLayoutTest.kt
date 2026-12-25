package com.grafito.finanzas.model

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLayoutTest {
    @Test fun defaultsAreSafe() {
        for (raw in listOf(null, "", "unknown||-2|bad")) assertEquals(HomeLayout(), HomeLayout.decode(raw))
    }

    @Test fun repairsOrderAndIgnoresUnknownSections() {
        val layout = HomeLayout.decode("RECENT,OLD,RECENT|OLD,SETUP|10|true")
        assertEquals(listOf(HomeSection.RECENT, HomeSection.BUDGET, HomeSection.SHORTCUTS, HomeSection.GOALS, HomeSection.CALENDAR, HomeSection.DEBTS, HomeSection.SETUP), layout.order)
        assertEquals(setOf(HomeSection.SETUP), layout.hidden)
        assertEquals(10, layout.recentCount)
    }

    @Test fun roundTripKeepsIndependentChoices() {
        val layout = HomeLayout(compact = true, recentCount = 3).moved(HomeSection.RECENT, -2).toggle(HomeSection.SETUP)
        assertEquals(layout, HomeLayout.decode(layout.encode()))
        assertEquals(layout, layout.moved(HomeSection.RECENT, -1))
        assertEquals(layout, layout.moved(HomeSection.SETUP, 1))
        assertEquals(emptySet<HomeSection>(), layout.toggle(HomeSection.SETUP).hidden)
    }
}
