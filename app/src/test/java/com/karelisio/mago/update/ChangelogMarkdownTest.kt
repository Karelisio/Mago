package com.karelisio.mago.update

import org.junit.Assert.assertEquals
import org.junit.Test

class ChangelogMarkdownTest {
    @Test
    fun headingsBulletsAndParagraphs() {
        val blocks = parseChangelog(
            """
            ## Nouveautés
            - Appli **native** (Kotlin)
            * Widget plus rapide

            Texte sur
            deux lignes.
            ### Corrections ###
            """.trimIndent()
        )
        assertEquals(
            listOf(
                MdBlock.Heading(2, listOf(MdSpan("Nouveautés"))),
                MdBlock.Bullet(listOf(MdSpan("Appli "), MdSpan("native", bold = true), MdSpan(" (Kotlin)"))),
                MdBlock.Bullet(listOf(MdSpan("Widget plus rapide"))),
                MdBlock.Paragraph(listOf(MdSpan("Texte sur deux lignes."))),
                MdBlock.Heading(3, listOf(MdSpan("Corrections")))
            ),
            blocks
        )
    }

    @Test
    fun emptyAndWindowsLineEndings() {
        assertEquals(emptyList<MdBlock>(), parseChangelog(""))
        assertEquals(emptyList<MdBlock>(), parseChangelog("\n  \n"))
        assertEquals(
            listOf(MdBlock.Bullet(listOf(MdSpan("a"))), MdBlock.Bullet(listOf(MdSpan("b")))),
            parseChangelog("- a\r\n- b\r\n")
        )
    }

    @Test
    fun hashWithoutSpaceIsText() {
        assertEquals(listOf(MdBlock.Paragraph(listOf(MdSpan("#1 en tête")))), parseChangelog("#1 en tête"))
    }

    @Test
    fun inlineBold() {
        assertEquals(listOf(MdSpan("tout", bold = true)), parseInline("**tout**"))
        assertEquals(listOf(MdSpan("a "), MdSpan("b", true), MdSpan(" c "), MdSpan("d", true)), parseInline("a **b** c **d**"))
        // Gras non fermé : gardé tel quel.
        assertEquals(listOf(MdSpan("a "), MdSpan("b", true), MdSpan(" c **d")), parseInline("a **b** c **d"))
        assertEquals(listOf(MdSpan("x **y")), parseInline("x **y"))
        assertEquals(emptyList<MdSpan>(), parseInline("****"))
    }
}
