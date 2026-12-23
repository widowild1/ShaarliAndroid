package com.straangli.shaarli.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle

fun parseSimpleMarkdown(
    rawText: String,
    linkColor: Color,
    codeBackground: Color
): AnnotatedString {
    val normalized = rawText.replace("\r\n", "\n")
    val lines = normalized.split('\n')

    return buildAnnotatedString {
        lines.forEachIndexed { lineIndex, rawLine ->
            var line = rawLine.trimEnd()

            // Titres # / ## / ###
            var headingStyle: SpanStyle? = null
            when {
                line.startsWith("### ") -> {
                    headingStyle = SpanStyle(fontWeight = FontWeight.SemiBold)
                    line = line.removePrefix("### ")
                }
                line.startsWith("## ") -> {
                    headingStyle = SpanStyle(fontWeight = FontWeight.Bold)
                    line = line.removePrefix("## ")
                }
                line.startsWith("# ") -> {
                    headingStyle = SpanStyle(fontWeight = FontWeight.Bold)
                    line = line.removePrefix("# ")
                }
                line.startsWith("- ") || line.startsWith("* ") -> {
                    append("• ")
                    line = line.drop(2)
                }
            }

            val startLineOffset = length
            parseInlineMarkdown(
                text = line,
                linkColor = linkColor,
                codeBackground = codeBackground
            )

            if (headingStyle != null && length > startLineOffset) {
                addStyle(headingStyle, startLineOffset, length)
            }

            if (lineIndex < lines.lastIndex) {
                append('\n')
            }
        }
    }
}

private fun AnnotatedString.Builder.parseInlineMarkdown(
    text: String,
    linkColor: Color,
    codeBackground: Color
) {
    val tokenRegex = Regex(
        """(\[[^\]]+\]\((https?://[^\s)]+)\))|(\*\*[^*]+\*\*)|(`[^`]+`)|(\*[^*\n]+\*)|(_[^_\n]+_)"""
    )

    var cursor = 0
    for (match in tokenRegex.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }

        val fullMatch = match.value
        when {
            // Lien [texte](url)
            match.groups[1] != null -> {
                val label = fullMatch.substringAfter("[").substringBefore("]")
                val url = match.groups[2]?.value.orEmpty()
                val link = LinkAnnotation.Url(
                    url = url,
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline
                        )
                    )
                )
                pushLink(link)
                append(label)
                pop()
            }

            // Gras **texte**
            match.groups[3] != null -> {
                val content = fullMatch.removePrefix("**").removeSuffix("**")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(content)
                }
            }

            // Code inline `code`
            match.groups[4] != null -> {
                val content = fullMatch.removePrefix("`").removeSuffix("`")
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground
                    )
                ) {
                    append(content)
                }
            }

            // Italique *texte* ou _texte_
            match.groups[5] != null || match.groups[6] != null -> {
                val content = fullMatch
                    .removePrefix("*")
                    .removeSuffix("*")
                    .removePrefix("_")
                    .removeSuffix("_")
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(content)
                }
            }
        }

        cursor = match.range.last + 1
    }

    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant
    val parsed = remember(markdown, linkColor, codeBackground) {
        parseSimpleMarkdown(
            rawText = markdown,
            linkColor = linkColor,
            codeBackground = codeBackground
        )
    }

    Text(
        text = parsed,
        modifier = modifier,
        style = style,
        maxLines = maxLines,
        overflow = overflow
    )
}