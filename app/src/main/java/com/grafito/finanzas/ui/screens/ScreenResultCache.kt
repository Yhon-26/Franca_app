package com.grafito.finanzas.ui.screens

/** Retains just the most recent result while switching tabs. Replaced when its input data changes. */
internal class ScreenResultCache<K, V> {
    private var entry: Pair<K, V>? = null

    operator fun get(key: K): V? = entry?.takeIf { it.first == key }?.second

    fun put(key: K, value: V) {
        entry = key to value
    }
}
