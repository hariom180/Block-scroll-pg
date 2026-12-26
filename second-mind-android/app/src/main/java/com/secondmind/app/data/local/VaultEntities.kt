package com.secondmind.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.util.UUID

object VaultCategories {
    const val TOOL = "Tool / Website"
    const val APP = "Android App"
    const val SFX = "SFX / Audio"
    const val SONG = "Viral Song"
    const val MOVIE = "Movie / Show"
    const val STUDY = "Study / Note"
    const val PLACE = "Place / Travel"
    const val PRODUCT = "Product"
    const val IDEA = "Idea / Hook"

    val all = listOf(TOOL, APP, SFX, SONG, MOVIE, STUDY, PLACE, PRODUCT, IDEA)

    fun shortLabel(category: String): String = when (category) {
        TOOL -> "Tools"
        APP -> "Apps"
        SFX -> "SFX"
        SONG -> "Songs"
        MOVIE -> "Movies"
        STUDY -> "Study"
        PLACE -> "Places"
        PRODUCT -> "Products"
        IDEA -> "Ideas"
        else -> category
    }
}

object ItemStatus {
    const val PENDING = "PENDING"
    const val RESEARCHING = "RESEARCHING"
    const val READY = "READY"
    const val NEEDS_CONTEXT = "NEEDS_CONTEXT"
    const val NEEDS_API_KEY = "NEEDS_API_KEY"
    const val FAILED = "FAILED"
}

@Entity(tableName = "vault_items")
data class VaultItemEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val sourceUrl: String = "",
    val sourcePlatform: String = "WEB", // YOUTUBE, INSTAGRAM, WEB, SCREENSHOT, TEXT, META_AI
    val rawSummaryText: String = "",
    val userGuidance: String = "",
    val localScreenshotPath: String? = null,

    val title: String = "Researching link...",
    val summary: String = "",
    val category: String = VaultCategories.TOOL,
    val primaryCtaLabel: String = "Open Link",
    val primaryUrl: String = "",
    val isPrimaryVerified: Boolean = false,
    val tagsCsv: String = "",
    /** Extra search words (Hindi, Hinglish, English synonyms) written by Gemini, comma separated. */
    @ColumnInfo(defaultValue = "''") val aliases: String = "",

    val status: String = ItemStatus.PENDING,
    val errorMessage: String = "",
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun tagList(): List<String> = tagsCsv
        .split(",")
        .map { it.trim().removePrefix("#") }
        .filter { it.isNotEmpty() }

    fun aliasList(): List<String> = aliases
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

@Fts4(contentEntity = VaultItemEntity::class)
@Entity(tableName = "vault_items_fts")
data class VaultItemFtsEntity(
    val title: String,
    val summary: String,
    val tagsCsv: String,
    val userGuidance: String,
    val rawSummaryText: String,
    val category: String
)

@Entity(
    tableName = "resolved_links",
    foreignKeys = [
        ForeignKey(
            entity = VaultItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["itemId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("itemId")]
)
data class ResolvedLinkEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val itemId: String,
    val label: String,
    val description: String = "",
    val entityType: String = "WEBSITE", // WEBSITE, ANDROID_APP, SONG, PLACE, PRODUCT, SOURCE
    val url: String,
    val ctaLabel: String = "Open",
    val isVerified: Boolean = false,
    val sortOrder: Int = 0
)

data class VaultItemWithLinks(
    @Embedded val item: VaultItemEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "itemId"
    )
    val links: List<ResolvedLinkEntity> = emptyList()
)
