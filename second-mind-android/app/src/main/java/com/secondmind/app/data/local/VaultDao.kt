package com.secondmind.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    @Transaction
    @Query("SELECT * FROM vault_items ORDER BY isPinned DESC, createdAt DESC")
    fun observeAllItems(): Flow<List<VaultItemWithLinks>>

    @Transaction
    @Query("SELECT * FROM vault_items WHERE id = :id LIMIT 1")
    fun observeItemById(id: String): Flow<VaultItemWithLinks?>

    @Transaction
    @Query("SELECT * FROM vault_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: String): VaultItemWithLinks?

    @Transaction
    @Query(
        """
        SELECT vault_items.* FROM vault_items
        JOIN vault_items_fts ON vault_items.rowid = vault_items_fts.rowid
        WHERE vault_items_fts MATCH :ftsQuery
        ORDER BY vault_items.isPinned DESC, vault_items.createdAt DESC
        """
    )
    fun searchItemsFts(ftsQuery: String): Flow<List<VaultItemWithLinks>>

    @Query("SELECT COUNT(*) FROM vault_items")
    suspend fun countItems(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: VaultItemEntity)

    @Update
    suspend fun updateItem(item: VaultItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLinks(links: List<ResolvedLinkEntity>)

    @Query("DELETE FROM resolved_links WHERE itemId = :itemId")
    suspend fun deleteLinksForItem(itemId: String)

    @Transaction
    suspend fun replaceItemAndLinks(item: VaultItemEntity, links: List<ResolvedLinkEntity>) {
        upsertItem(item)
        deleteLinksForItem(item.id)
        if (links.isNotEmpty()) {
            insertLinks(links)
        }
    }

    @Query("UPDATE vault_items SET isPinned = :pinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean, updatedAt: Long = System.currentTimeMillis())

    /** Search words only: leaves updatedAt alone so the save does not jump in "recent". */
    @Query("UPDATE vault_items SET aliases = :aliases WHERE id = :id")
    suspend fun setAliases(id: String, aliases: String)

    @Query("UPDATE vault_items SET status = :status, errorMessage = :errorMessage, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, errorMessage: String = "", updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT id FROM vault_items WHERE status IN (:statuses)")
    suspend fun idsWithStatus(statuses: List<String>): List<String>

    @Query("DELETE FROM vault_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM vault_items")
    suspend fun deleteAll()
}
