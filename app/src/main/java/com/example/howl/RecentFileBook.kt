package com.example.howl

import kotlinx.serialization.Serializable

@Serializable
data class RecentFile(val id: String, val number: Int, val uri: String, val name: String,
                      val available: Boolean = true)

/** Pure history model; paths are private phone storage and never part of the watch contract. */
class RecentFileBook(initial: List<RecentFile>, private val newId: () -> String, next: Int = 1) {
    var entries = initial.distinctBy { it.uri }.take(20); private set
    var nextNumber = maxOf(next, (initial.maxOfOrNull { it.number } ?: 0) + 1); private set
    fun opened(uri: String, name: String) {
        val prior = entries.find { it.uri == uri }
        val entry = RecentFile(prior?.id ?: newId(), prior?.number ?: nextNumber++, uri,
            name.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }.take(80))
        entries = (listOf(entry) + entries.filterNot { it.uri == uri }).take(20)
    }
    fun unavailable(id: String) { entries = entries.map { if (it.id == id) it.copy(available = false) else it } }
    fun forget(id: String) { entries = entries.filterNot { it.id == id } }
    fun clear() { entries = emptyList() }
}
