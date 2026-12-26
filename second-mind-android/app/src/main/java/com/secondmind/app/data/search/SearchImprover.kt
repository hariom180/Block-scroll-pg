package com.secondmind.app.data.search

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultDao
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.remote.BackupAiClient
import com.secondmind.app.data.remote.GeminiException
import com.secondmind.app.data.remote.GeminiResearchClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Gives older saves their Hindi / Hinglish / English search words ("aliases"). New saves get them while they are
 * researched; this is only for saves made before that. A handful of saves go in each Gemini request, so the whole
 * vault needs only a few requests, and it only runs when the person taps the button.
 */
class SearchImprover(
    private val client: GeminiResearchClient,
    private val dao: VaultDao,
    private val settings: () -> UserSettings,
    /** Takes over when Gemini is out of free requests, or does the job when there is no Gemini key. */
    private val backup: BackupAiClient? = null
) {
    data class Outcome(val updated: Int, val message: String)

    /** Saves that are ready and still have no search words. */
    fun pending(items: List<VaultItemWithLinks>): List<VaultItemWithLinks> =
        items.filter { w ->
            val i = w.item
            i.aliases.isBlank() && i.status == ItemStatus.READY && (i.summary.isNotBlank() || i.tagsCsv.isNotBlank())
        }

    fun requestsNeeded(count: Int): Int = (count + BATCH - 1) / BATCH

    suspend fun run(items: List<VaultItemWithLinks>, onProgress: (done: Int, total: Int) -> Unit): Outcome {
        val s = settings()
        val hasBackup = backup?.isConfigured() == true
        if (s.geminiApiKey.isBlank() && !hasBackup) return Outcome(0, "Add your Gemini key in Settings first.")
        val todo = pending(items)
        if (todo.isEmpty()) return Outcome(0, "All your saves already have search words.")

        var updated = 0
        var done = 0
        onProgress(0, todo.size)
        for (batch in todo.chunked(BATCH)) {
            val lines = batch.mapIndexed { n, w -> line(n + 1, w) }
            val found = try {
                withContext(Dispatchers.IO) {
                    if (s.geminiApiKey.isBlank()) {
                        backup!!.suggestAliases(lines)
                    } else {
                        try {
                            client.suggestAliases(s.geminiApiKey, s.geminiModel, lines)
                        } catch (e: GeminiException) {
                            // Gemini refused (often its free limit): the backup AI can write these words too.
                            if (hasBackup) backup!!.suggestAliases(lines) else throw e
                        }
                    }
                }
            } catch (e: Exception) {
                val more = todo.size - done
                val why = e.message.orEmpty().take(140)
                return Outcome(updated, "Stopped after $updated saves ($more left). $why")
            }
            // Saved even if the screen is closed meanwhile: the tokens are already spent.
            withContext(NonCancellable + Dispatchers.IO) {
                found.forEach { (n, words) ->
                    val w = batch.getOrNull(n - 1) ?: return@forEach
                    dao.setAliases(w.item.id, words.joinToString(","))
                    updated++
                }
            }
            done += batch.size
            onProgress(done, todo.size)
        }
        val missed = todo.size - updated
        return Outcome(
            updated,
            if (missed == 0) "Done. $updated saves can now be found with Hindi, Hinglish and English words."
            else "Done for $updated saves. $missed got no words this time; tap again to retry them."
        )
    }

    private fun line(n: Int, w: VaultItemWithLinks): String {
        val i = w.item
        return listOf(
            n.toString(),
            i.title.take(60).replace('|', '/'),
            VaultCategories.shortLabel(i.category),
            i.tagList().take(5).joinToString(",").replace('|', '/'),
            i.summary.take(80).replace('|', '/').replace('\n', ' ')
        ).joinToString("|")
    }

    companion object {
        const val BATCH = 15
    }
}
