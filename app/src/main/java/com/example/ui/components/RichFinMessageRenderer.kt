package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class FinFontStyle(val label: String, val fontFamily: FontFamily) {
    SANS("Modern Sans", FontFamily.SansSerif),
    SERIF("Executive Serif", FontFamily.Serif),
    MONO("Analyst Mono", FontFamily.Monospace);

    companion object {
        fun fromKey(raw: String?): FinFontStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SANS
    }
}

enum class FinPlanItemStatus {
    DONE, PENDING, FAILED;

    fun next(): FinPlanItemStatus = when (this) {
        PENDING -> DONE
        DONE -> FAILED
        FAILED -> PENDING
    }

    fun prefix(): String = name.lowercase()
}

data class FinPlanItem(
    val status: FinPlanItemStatus,
    val text: String
)

sealed interface FinBlock {
    data class Heading(val level: Int, val text: String) : FinBlock
    data class Paragraph(val text: String) : FinBlock
    data class Bullet(val marker: String, val text: String) : FinBlock
    data class CodeBlock(val language: String, val code: String) : FinBlock
    data class MathBlock(val rawLatex: String, val rendered: String) : FinBlock
    data object Divider : FinBlock
    data class QuestionWindow(val title: String, val prompt: String, val options: List<String>) : FinBlock
    data class PlanWindow(val title: String, val items: List<FinPlanItem>) : FinBlock
}

object FinRichParser {
    private val SUPERSCRIPT_MAP = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ'
    )
    private val SUBSCRIPT_MAP = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'i' to 'ᵢ', 'o' to 'ₒ', 'x' to 'ₓ'
    )

    fun latexToUnicode(raw: String): String {
        var out = raw.trim()
        // Unwrap text/mathrm/mathbf wrappers
        val textWrapper = Regex("""\\(?:text|mathrm|mathbf|mathit)\{([^{}]*)\}""")
        repeat(3) {
            out = textWrapper.replace(out) { it.groupValues[1] }
        }
        // Fractions \frac{a}{b} -> (a)/(b)
        val fracRegex = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
        repeat(3) {
            out = fracRegex.replace(out) { m -> "(${m.groupValues[1]}) / (${m.groupValues[2]})" }
        }
        // Roots \sqrt{x} -> √(x)
        out = Regex("""\\sqrt\{([^{}]+)\}""").replace(out) { "√(${it.groupValues[1]})" }

        val replacements = listOf(
            "\\times" to "×",
            "\\cdot" to "·",
            "\\div" to "÷",
            "\\pm" to "±",
            "\\mp" to "∓",
            "\\approx" to "≈",
            "\\neq" to "≠",
            "\\ne" to "≠",
            "\\leq" to "≤",
            "\\le" to "≤",
            "\\geq" to "≥",
            "\\ge" to "≥",
            "\\sum" to "∑",
            "\\prod" to "∏",
            "\\int" to "∫",
            "\\infty" to "∞",
            "\\rightarrow" to "→",
            "\\to" to "→",
            "\\leftarrow" to "←",
            "\\Rightarrow" to "⇒",
            "\\alpha" to "α",
            "\\beta" to "β",
            "\\gamma" to "γ",
            "\\delta" to "δ",
            "\\Delta" to "Δ",
            "\\theta" to "θ",
            "\\lambda" to "λ",
            "\\mu" to "μ",
            "\\pi" to "π",
            "\\sigma" to "σ",
            "\\Sigma" to "Σ",
            "\\omega" to "ω",
            "\\Omega" to "Ω",
            "\\%" to "%",
            "\\$" to "$",
            "\\left" to "",
            "\\right" to ""
        )
        replacements.forEach { (k, v) -> out = out.replace(k, v) }

        out = Regex("""\^\{([^{}]+)\}""").replace(out) { m ->
            m.groupValues[1].map { SUPERSCRIPT_MAP[it] ?: it }.joinToString("")
        }
        out = Regex("""\^([0-9ni])""").replace(out) { m ->
            m.groupValues[1].map { SUPERSCRIPT_MAP[it] ?: it }.joinToString("")
        }
        out = Regex("""_\{([^{}]+)\}""").replace(out) { m ->
            m.groupValues[1].map { SUBSCRIPT_MAP[it] ?: it }.joinToString("")
        }
        out = Regex("""_([0-9aeiox])""").replace(out) { m ->
            m.groupValues[1].map { SUBSCRIPT_MAP[it] ?: it }.joinToString("")
        }
        return out.replace("{", "").replace("}", "").replace(Regex("\\s+"), " ").trim()
    }

    fun parseBlocks(rawText: String): List<FinBlock> {
        if (rawText.isBlank()) return emptyList()
        val lines = rawText.replace("\r\n", "\n").lines()
        val blocks = mutableListOf<FinBlock>()
        var i = 0
        val paragraphBuf = StringBuilder()

        fun flushParagraph() {
            val content = paragraphBuf.toString().trim()
            if (content.isNotEmpty()) {
                blocks += FinBlock.Paragraph(content)
            }
            paragraphBuf.clear()
        }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            // Fenced code block ```
            if (trimmed.startsWith("```")) {
                flushParagraph()
                val lang = trimmed.removePrefix("```").trim()
                val codeBuf = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    if (codeBuf.isNotEmpty()) codeBuf.append('\n')
                    codeBuf.append(lines[i])
                    i++
                }
                blocks += FinBlock.CodeBlock(lang, codeBuf.toString())
                i++
                continue
            }

            // Display math block $$...$$ or \[...\]
            if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
                flushParagraph()
                val closing = if (trimmed.startsWith("$$")) "$$" else "\\]"
                val mathBuf = StringBuilder(
                    trimmed.removePrefix("$$").removePrefix("\\[").trim()
                )
                if (trimmed.length > 2 && trimmed.endsWith(closing)) {
                    val inner = mathBuf.toString().removeSuffix(closing).trim()
                    blocks += FinBlock.MathBlock(inner, latexToUnicode(inner))
                    i++
                    continue
                }
                i++
                while (i < lines.size) {
                    val cur = lines[i].trim()
                    if (cur.endsWith(closing)) {
                        val part = cur.removeSuffix(closing).trim()
                        if (part.isNotEmpty()) {
                            if (mathBuf.isNotEmpty()) mathBuf.append(' ')
                            mathBuf.append(part)
                        }
                        break
                    } else {
                        if (mathBuf.isNotEmpty()) mathBuf.append(' ')
                        mathBuf.append(cur)
                    }
                    i++
                }
                val rawLatex = mathBuf.toString().trim()
                blocks += FinBlock.MathBlock(rawLatex, latexToUnicode(rawLatex))
                i++
                continue
            }

            // Interactive Question Window: [[QUESTION|title|prompt|opt1;opt2]]
            if (trimmed.startsWith("[[QUESTION|") && trimmed.endsWith("]]")) {
                flushParagraph()
                val body = trimmed.removePrefix("[[QUESTION|").removeSuffix("]]")
                val parts = body.split("|")
                val title = parts.getOrNull(0)?.trim()?.ifBlank { "Fin Needs Your Input" } ?: "Fin Needs Your Input"
                val prompt = parts.getOrNull(1)?.trim().orEmpty()
                val options = parts.getOrNull(2)?.split(";")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                blocks += FinBlock.QuestionWindow(title, prompt, options)
                i++
                continue
            }

            // Interactive Plan Window: [[PLAN|title|done:step|pending:step|failed:step]]
            if (trimmed.startsWith("[[PLAN|") && trimmed.endsWith("]]")) {
                flushParagraph()
                val body = trimmed.removePrefix("[[PLAN|").removeSuffix("]]")
                val parts = body.split("|")
                val title = parts.getOrNull(0)?.trim()?.ifBlank { "Execution Plan" } ?: "Execution Plan"
                val items = parts.drop(1).mapNotNull { token ->
                    val clean = token.trim()
                    if (clean.isBlank()) return@mapNotNull null
                    when {
                        clean.startsWith("done:", ignoreCase = true) ->
                            FinPlanItem(FinPlanItemStatus.DONE, clean.substringAfter(":").trim())
                        clean.startsWith("failed:", ignoreCase = true) ->
                            FinPlanItem(FinPlanItemStatus.FAILED, clean.substringAfter(":").trim())
                        clean.startsWith("pending:", ignoreCase = true) ->
                            FinPlanItem(FinPlanItemStatus.PENDING, clean.substringAfter(":").trim())
                        clean.startsWith("[x]", ignoreCase = true) ->
                            FinPlanItem(FinPlanItemStatus.DONE, clean.drop(3).trim())
                        clean.startsWith("[!]", ignoreCase = true) ->
                            FinPlanItem(FinPlanItemStatus.FAILED, clean.drop(3).trim())
                        clean.startsWith("[ ]", ignoreCase = true) ->
                            FinPlanItem(FinPlanItemStatus.PENDING, clean.drop(3).trim())
                        else -> FinPlanItem(FinPlanItemStatus.PENDING, clean)
                    }
                }
                blocks += FinBlock.PlanWindow(title, items)
                i++
                continue
            }

            // Blank line
            if (trimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }

            // Dividers: --- or ___ or single -
            if (trimmed == "-" || trimmed.matches(Regex("^[-_]{3,}$"))) {
                flushParagraph()
                blocks += FinBlock.Divider
                i++
                continue
            }

            // Headings #, ##, ###
            val headingMatch = Regex("^(#{1,4})\\s+(.+)$").find(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                blocks += FinBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = headingMatch.groupValues[2].trim()
                )
                i++
                continue
            }

            // Bullet or numbered list
            val bulletMatch = Regex("^([-*•]|\\d+\\.)\\s+(.+)$").find(trimmed)
            if (bulletMatch != null) {
                flushParagraph()
                val marker = if (bulletMatch.groupValues[1].endsWith(".")) bulletMatch.groupValues[1] else "•"
                blocks += FinBlock.Bullet(marker, bulletMatch.groupValues[2].trim())
                i++
                continue
            }

            if (paragraphBuf.isNotEmpty()) paragraphBuf.append(' ')
            paragraphBuf.append(trimmed)
            i++
        }
        flushParagraph()
        return blocks
    }

    /**
     * Toggles a plan item's status right inside the stored [[PLAN|...]] tag so state persists seamlessly.
     */
    fun togglePlanItemInRawText(rawText: String, targetPlanIndex: Int, targetItemIndex: Int): String {
        var currentPlanIdx = -1
        return rawText.lines().joinToString("\n") { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("[[PLAN|") && trimmed.endsWith("]]")) {
                currentPlanIdx++
                if (currentPlanIdx == targetPlanIndex) {
                    val body = trimmed.removePrefix("[[PLAN|").removeSuffix("]]")
                    val parts = body.split("|").toMutableList()
                    val stepOffset = targetItemIndex + 1
                    if (stepOffset in 1 until parts.size) {
                        val token = parts[stepOffset].trim()
                        val (curStatus, label) = when {
                            token.startsWith("done:", true) -> FinPlanItemStatus.DONE to token.substringAfter(":").trim()
                            token.startsWith("failed:", true) -> FinPlanItemStatus.FAILED to token.substringAfter(":").trim()
                            token.startsWith("pending:", true) -> FinPlanItemStatus.PENDING to token.substringAfter(":").trim()
                            else -> FinPlanItemStatus.PENDING to token
                        }
                        parts[stepOffset] = "${curStatus.next().prefix()}:$label"
                        "[[PLAN|${parts.joinToString("|")}]]"
                    } else line
                } else line
            } else line
        }
    }

    private val INLINE_TOKEN_REGEX = Regex(
        """\*\*(.+?)\*\*|__(.+?)__|~~(.+?)~~|--(.+?)--|`([^`]+)`|\(\((.+?)\)\)|//(.+?)//|\^\^(.+?)\^\^|_\{([^{}]+)\}|\\\((.+?)\\\)|\$([^$]+)\$|\*(.+?)\*"""
    )

    fun buildInlineStyledText(
        raw: String,
        codeBg: Color,
        codeFg: Color,
        badgeBg: Color,
        badgeFg: Color,
        mathFg: Color
    ): AnnotatedString = buildAnnotatedString {
        var lastIndex = 0
        for (match in INLINE_TOKEN_REGEX.findAll(raw)) {
            if (match.range.first > lastIndex) {
                append(raw.substring(lastIndex, match.range.first))
            }
            when {
                match.groups[1] != null -> { // **bold**
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(match.groups[1]!!.value)
                    pop()
                }
                match.groups[2] != null -> { // __underline__
                    pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
                    append(match.groups[2]!!.value)
                    pop()
                }
                match.groups[3] != null || match.groups[4] != null -> { // ~~strike~~ or --strike--
                    val txt = (match.groups[3] ?: match.groups[4])!!.value
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    append(txt)
                    pop()
                }
                match.groups[5] != null -> { // `mono`
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            color = codeFg
                        )
                    )
                    append(" ${match.groups[5]!!.value} ")
                    pop()
                }
                match.groups[6] != null -> { // ((callout))
                    pushStyle(
                        SpanStyle(
                            fontWeight = FontWeight.SemiBold,
                            background = badgeBg,
                            color = badgeFg
                        )
                    )
                    append(" ${match.groups[6]!!.value} ")
                    pop()
                }
                match.groups[7] != null || match.groups[12] != null -> { // //italic// or *italic*
                    val txt = (match.groups[7] ?: match.groups[12])!!.value
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(txt)
                    pop()
                }
                match.groups[8] != null -> { // ^^superscript^^
                    pushStyle(
                        SpanStyle(
                            baselineShift = BaselineShift.Superscript,
                            fontSize = 11.sp
                        )
                    )
                    append(match.groups[8]!!.value)
                    pop()
                }
                match.groups[9] != null -> { // _{subscript}
                    pushStyle(
                        SpanStyle(
                            baselineShift = BaselineShift.Subscript,
                            fontSize = 11.sp
                        )
                    )
                    append(match.groups[9]!!.value)
                    pop()
                }
                match.groups[10] != null || match.groups[11] != null -> { // \(...\) or $...$
                    val latex = (match.groups[10] ?: match.groups[11])!!.value
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            color = mathFg,
                            background = codeBg
                        )
                    )
                    append(" ${latexToUnicode(latex)} ")
                    pop()
                }
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < raw.length) {
            append(raw.substring(lastIndex))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RichFinMessageContent(
    messageId: String,
    rawText: String,
    fontStyle: FinFontStyle,
    onSubmitQuestionReply: (String) -> Unit,
    onTogglePlanStep: (messageId: String, planBlockIndex: Int, itemIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val blocks = remember(rawText) { FinRichParser.parseBlocks(rawText) }
    val codeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    val codeFg = MaterialTheme.colorScheme.primary
    val badgeBg = MaterialTheme.colorScheme.secondaryContainer
    val badgeFg = MaterialTheme.colorScheme.onSecondaryContainer
    val mathFg = MaterialTheme.colorScheme.tertiary

    var planBlockCounter = 0

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is FinBlock.Heading -> {
                    val textStyle = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }.copy(fontFamily = fontStyle.fontFamily, fontWeight = FontWeight.Bold)
                    Text(
                        text = FinRichParser.buildInlineStyledText(block.text, codeBg, codeFg, badgeBg, badgeFg, mathFg),
                        style = textStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                is FinBlock.Paragraph -> {
                    Text(
                        text = FinRichParser.buildInlineStyledText(block.text, codeBg, codeFg, badgeBg, badgeFg, mathFg),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = fontStyle.fontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                is FinBlock.Bullet -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = block.marker,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = fontStyle.fontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = FinRichParser.buildInlineStyledText(block.text, codeBg, codeFg, badgeBg, badgeFg, mathFg),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = fontStyle.fontFamily),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is FinBlock.CodeBlock -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (block.language.isNotBlank()) {
                                Text(
                                    text = block.language.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            Text(
                                text = block.code,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            )
                        }
                    }
                }

                is FinBlock.MathBlock -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Functions,
                                contentDescription = "Formula",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = block.rendered,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                FinBlock.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 2.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                }

                is FinBlock.QuestionWindow -> {
                    FinInteractiveQuestionWindow(
                        window = block,
                        fontFamily = fontStyle.fontFamily,
                        onSubmit = onSubmitQuestionReply
                    )
                }

                is FinBlock.PlanWindow -> {
                    val thisPlanIndex = planBlockCounter
                    planBlockCounter++
                    FinInteractivePlanWindow(
                        window = block,
                        fontFamily = fontStyle.fontFamily,
                        onToggleStep = { itemIdx ->
                            onTogglePlanStep(messageId, thisPlanIndex, itemIdx)
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FinInteractiveQuestionWindow(
    window: FinBlock.QuestionWindow,
    fontFamily: FontFamily,
    onSubmit: (String) -> Unit
) {
    var answerText by remember(window.prompt) { mutableStateOf("") }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.HelpOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = window.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = fontFamily, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (window.prompt.isNotBlank()) {
                Text(
                    text = window.prompt,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = fontFamily),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (window.options.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    window.options.forEach { opt ->
                        AssistChip(
                            onClick = { onSubmit(opt) },
                            label = { Text(opt, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = answerText,
                    onValueChange = { answerText = it },
                    placeholder = { Text("Enter your answer...") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("question_window_input"),
                    shape = RoundedCornerShape(12.dp)
                )
                Button(
                    onClick = {
                        val trimmed = answerText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSubmit(trimmed)
                            answerText = ""
                        }
                    },
                    enabled = answerText.isNotBlank(),
                    modifier = Modifier.testTag("question_window_submit")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Submit reply", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun FinInteractivePlanWindow(
    window: FinBlock.PlanWindow,
    fontFamily: FontFamily,
    onToggleStep: (Int) -> Unit
) {
    val doneCount = window.items.count { it.status == FinPlanItemStatus.DONE }
    val failedCount = window.items.count { it.status == FinPlanItemStatus.FAILED }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f),
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.16f)
                        )
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = window.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = fontFamily, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "$doneCount/${window.items.size} done" + if (failedCount > 0) " · $failedCount failed" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            window.items.forEachIndexed { idx, item ->
                val statusLabel = when (item.status) {
                    FinPlanItemStatus.DONE -> "Done"
                    FinPlanItemStatus.PENDING -> "Pending"
                    FinPlanItemStatus.FAILED -> "Failed"
                }
                val statusColor = when (item.status) {
                    FinPlanItemStatus.DONE -> MaterialTheme.colorScheme.secondary
                    FinPlanItemStatus.PENDING -> MaterialTheme.colorScheme.primary
                    FinPlanItemStatus.FAILED -> MaterialTheme.colorScheme.error
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onToggleStep(idx) }
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                        .testTag("plan_step_$idx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (item.status) {
                        FinPlanItemStatus.DONE -> {
                            FinOutlineVectorGlyph(
                                kind = FinGlyphKind.CHECK_DONE,
                                color = statusColor,
                                size = 20.dp
                            )
                        }
                        FinPlanItemStatus.FAILED -> {
                            FinOutlineVectorGlyph(
                                kind = FinGlyphKind.FAIL_ALERT,
                                color = statusColor,
                                size = 20.dp
                            )
                        }
                        FinPlanItemStatus.PENDING -> {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .border(2.dp, statusColor, CircleShape)
                            )
                        }
                    }
                    Text(
                        text = item.text,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = fontFamily,
                            textDecoration = if (item.status == FinPlanItemStatus.FAILED) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (item.status == FinPlanItemStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = "Tap any step to mark Done, Failed, or Pending",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
