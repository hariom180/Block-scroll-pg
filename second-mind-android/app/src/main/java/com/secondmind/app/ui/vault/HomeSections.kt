package com.secondmind.app.ui.vault

import com.secondmind.app.data.local.VaultItemWithLinks

/**
 * The Home list in three separate parts: what is pinned, the newest few saves, and everything older.
 * A save is in exactly one part, so nothing shows twice.
 */
data class HomeSections(
    val pinned: List<VaultItemWithLinks>,
    val recent: List<VaultItemWithLinks>,
    val earlier: List<VaultItemWithLinks>
) {
    companion object {
        const val RECENT_COUNT = 6

        fun of(ready: List<VaultItemWithLinks>): HomeSections {
            val pinned = ready.filter { it.item.isPinned }.sortedByDescending { it.item.createdAt }
            val rest = ready.filter { !it.item.isPinned }.sortedByDescending { it.item.createdAt }
            return HomeSections(pinned, rest.take(RECENT_COUNT), rest.drop(RECENT_COUNT))
        }
    }
}
