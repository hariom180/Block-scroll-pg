package com.secondmind.app

import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.imagePaths
import com.secondmind.app.data.local.toImagePathColumn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A save keeps its pictures in one column, so older saves with a single path must keep working. */
class ImageAttachmentsTest {
    @Test
    fun oneOldPathIsAListOfOne() {
        val item = VaultItemEntity(id = "a", localScreenshotPath = "/data/screenshots/a.jpg")
        assertEquals(listOf("/data/screenshots/a.jpg"), item.imagePaths)
    }

    @Test
    fun noPathsIsAnEmptyList() {
        assertEquals(emptyList<String>(), VaultItemEntity(id = "a").imagePaths)
        assertEquals(emptyList<String>(), VaultItemEntity(id = "a", localScreenshotPath = "").imagePaths)
    }

    @Test
    fun severalPathsGoInAndComeBackInOrder() {
        val paths = listOf("/x/1.jpg", "/x/2.jpg", "/x/3.jpg")
        val item = VaultItemEntity(id = "a", localScreenshotPath = paths.toImagePathColumn())
        assertEquals(paths, item.imagePaths)
    }

    @Test
    fun emptyListStoresNothing() {
        assertNull(emptyList<String>().toImagePathColumn())
    }
}
