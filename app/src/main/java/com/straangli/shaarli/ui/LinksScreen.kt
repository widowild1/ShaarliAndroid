@Composable
private fun MarkdownDescriptionText(
    markdown: String,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val lines = remember(markdown) {
        markdown.replace("\r\n", "\n").split("\n")
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        lines.take(if (maxLines == Int.MAX_VALUE) lines.size else maxLines * 2).forEach { rawLine ->
            val trimmed = rawLine.trimEnd()
            if (trimmed.isBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                return@forEach
            }

            val headingMatch = Regex("""^(#{1,6})\s+(.*)$""").find(trimmed)
            val quoteMatch = Regex("""^>\s?(.*)$""").find(trimmed)
            val bulletMatch = Regex("""^[-*+]\s+(.*)$""").find(trimmed)
            val orderedMatch = Regex("""^(\d+)\.\s+(.*)$""").find(trimmed)

            val (displayText, style, isQuote) = when {
                headingMatch != null -> {
                    val level = headingMatch.groupValues[1].length
                    val hStyle = when (level) {
                        1 -> MaterialTheme.typography.titleMedium
                        2 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    }
                    Triple(headingMatch.groupValues[2], hStyle, false)
                }
                quoteMatch != null -> {
                    Triple("« ${quoteMatch.groupValues[1]} »", MaterialTheme.typography.bodyMedium.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic), true)
                }
                bulletMatch != null -> {
                    Triple("• ${bulletMatch.groupValues[1]}", MaterialTheme.typography.bodyMedium, false)
                }
                orderedMatch != null -> {
                    Triple("${orderedMatch.groupValues[1]}. ${orderedMatch.groupValues[2]}", MaterialTheme.typography.bodyMedium, false)
                }
                else -> {
                    Triple(trimmed, MaterialTheme.typography.bodyMedium, false)
                }
            }

            val annotated = remember(displayText) {
                parseInlineMarkdown(displayText)
            }

            Text(
                text = annotated,
                style = style,
                color = if (isQuote) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = if (maxLines == Int.MAX_VALUE) Int.MAX_VALUE else 3,
                overflow = overflow
            )
        }
    }
}

private fun parseInlineMarkdown(text: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end)
                    val startIdx = builder.length
                    builder.append(inner)
                    builder.addStyle(
                        androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold),
                        startIdx,
                        builder.length
                    )
                    i = end + 2
                    continue
                }
            }
            text[i] == '*' || text[i] == '_' -> {
                val delim = text[i]
                val end = text.indexOf(delim, i + 1)
                if (end > i + 1) {
                    val inner = text.substring(i + 1, end)
                    val startIdx = builder.length
                    builder.append(inner)
                    builder.addStyle(
                        androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                        startIdx,
                        builder.length
                    )
                    i = end + 1
                    continue
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    val inner = text.substring(i + 1, end)
                    val startIdx = builder.length
                    builder.append(inner)
                    builder.addStyle(
                        androidx.compose.ui.text.SpanStyle(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        ),
                        startIdx,
                        builder.length
                    )
                    i = end + 1
                    continue
                }
            }
            text[i] == '[' -> {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        val linkUrl = text.substring(closeBracket + 2, closeParen)
                        val startIdx = builder.length
                        builder.append("$label ($linkUrl)")
                        builder.addStyle(
                            androidx.compose.ui.text.SpanStyle(
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                            ),
                            startIdx,
                            builder.length
                        )
                        i = closeParen + 1
                        continue
                    }
                }
            }
        }
        builder.append(text[i])
        i += 1
    }
    return builder.toAnnotatedString()
}
