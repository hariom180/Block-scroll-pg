package com.secondmind.app

import com.secondmind.app.share.PasteOutcome
import com.secondmind.app.share.classifyEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Typing stays in the field; a pasted link goes to the link line; a long paste becomes its own box. */
class PasteRulesTest {
    @Test
    fun typingOneLetterStaysInTheField() {
        val out = classifyEdit("find the mov", "find the movi", haveLink = false)
        assertEquals(PasteOutcome.Typed("find the movi"), out)
    }

    @Test
    fun aPastedLinkMovesToTheLinkLine() {
        val out = classifyEdit("note: ", "note: https://youtu.be/abc123XYZ00", haveLink = false)
        assertEquals(PasteOutcome.Link("https://youtu.be/abc123XYZ00", "note:"), out)
    }

    @Test
    fun aPastedLinkStaysWhenThereIsAlreadyALink() {
        val text = "https://youtu.be/abc123XYZ00"
        assertEquals(PasteOutcome.Typed(text), classifyEdit("", text, haveLink = true))
    }

    @Test
    fun aLongPasteBecomesItsOwnBox() {
        val long = "word ".repeat(80).trim()
        val out = classifyEdit("keep this", "keep this $long", haveLink = false)
        assertTrue(out is PasteOutcome.LongText)
        out as PasteOutcome.LongText
        assertEquals(long, out.chunk)
        assertEquals("keep this", out.remaining)
    }

    @Test
    fun aMediumPasteStaysInTheField() {
        val medium = "a sentence of about forty characters."
        val out = classifyEdit("", medium, haveLink = false)
        assertEquals(PasteOutcome.Typed(medium), out)
    }
}
