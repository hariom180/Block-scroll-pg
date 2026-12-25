package com.secondmind.app.data.local

import java.io.File

/** The most pictures one save can hold. */
const val MAX_SAVE_IMAGES = 5

private const val SEPARATOR = "|"

/**
 * The picture files of a save. One column holds them all, joined with "|", so a save made
 * before this change (one path, no separator) still reads as a list of one.
 */
val VaultItemEntity.imagePaths: List<String>
    get() = localScreenshotPath.orEmpty().split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

/** Only the pictures that are still on the phone. */
val VaultItemEntity.existingImageFiles: List<File>
    get() = imagePaths.map { File(it) }.filter { it.exists() && it.length() > 0 }

/** Turns picture paths back into the single column value; null when there are none. */
fun List<String>.toImagePathColumn(): String? = if (isEmpty()) null else joinToString(SEPARATOR)
