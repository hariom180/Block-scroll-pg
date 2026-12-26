package com.secondmind.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Database upgrades. Each one only adds to the tables, so the saves already on the phone are kept.
 * Never raise the database version without adding the step here: without it Room would start from an empty vault.
 */
object VaultMigrations {
    /** v2: search words (Hindi / Hinglish / English) for each save. */
    val V1_TO_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE vault_items ADD COLUMN aliases TEXT NOT NULL DEFAULT ''")
        }
    }

    val all: Array<Migration> = arrayOf(V1_TO_2)
}
