package com.karelisio.mago.update

/** Morceau de texte d'une ligne de changelog, en gras ou non. */
data class MdSpan(val text: String, val bold: Boolean = false)

/** Bloc de changelog : titre (#), puce (-, *, +) ou paragraphe. */
sealed interface MdBlock {
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock
    data class Bullet(val spans: List<MdSpan>) : MdBlock
    data class Paragraph(val spans: List<MdSpan>) : MdBlock
}

private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
private val BULLET = Regex("^\\s*[-*+]\\s+(.*)$")

/**
 * Markdown minimal des notes de release (corps de la release GitHub, tiré de
 * CHANGELOG.md) : titres `#`, puces `-`, gras `**…**`. Les lignes consécutives
 * d'un paragraphe sont jointes ; une ligne vide les sépare. Le reste est
 * gardé tel quel (pas de liens, d'italique ni de code).
 */
fun parseChangelog(markdown: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val paragraph = StringBuilder()
    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks += MdBlock.Paragraph(parseInline(paragraph.toString()))
            paragraph.clear()
        }
    }
    for (raw in markdown.lines()) {
        val line = raw.trimEnd()
        if (line.isBlank()) {
            flushParagraph()
            continue
        }
        val heading = HEADING.matchEntire(line.trimStart())
        val bullet = BULLET.matchEntire(line)
        when {
            heading != null -> {
                flushParagraph()
                val text = heading.groupValues[2]
                if (text.isNotBlank()) blocks += MdBlock.Heading(heading.groupValues[1].length, parseInline(text))
            }
            bullet != null -> {
                flushParagraph()
                blocks += MdBlock.Bullet(parseInline(bullet.groupValues[1].trim()))
            }
            else -> {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(line.trim())
            }
        }
    }
    flushParagraph()
    return blocks
}

/** Gras `**…**` d'une ligne ; un `**` sans fermeture reste du texte. */
fun parseInline(text: String): List<MdSpan> {
    val parts = text.split("**")
    // Nombre impair de séparateurs : le dernier n'est pas fermé, on le rend tel quel.
    val closedCount = if (parts.size % 2 == 0) parts.size - 1 else parts.size
    val spans = mutableListOf<MdSpan>()
    for (i in 0 until closedCount) {
        spans += MdSpan(parts[i], bold = i % 2 == 1)
    }
    if (closedCount < parts.size) {
        spans += MdSpan("**" + parts.subList(closedCount, parts.size).joinToString("**"))
    }
    // Fusion des morceaux voisins de même style, morceaux vides retirés.
    val merged = mutableListOf<MdSpan>()
    for (span in spans) {
        if (span.text.isEmpty()) continue
        val last = merged.lastOrNull()
        if (last != null && last.bold == span.bold) {
            merged[merged.lastIndex] = MdSpan(last.text + span.text, span.bold)
        } else {
            merged += span
        }
    }
    return merged
}
