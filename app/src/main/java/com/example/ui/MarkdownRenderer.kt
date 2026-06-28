package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A highly tailored, lightweight Markdown renderer for ZYANX.
 * Parses headers, bolding, inline code, lists, and full multi-line code blocks.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    val clipboardManager = LocalClipboardManager.current
    val blocks = rememberMarkdownBlocks(text)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (block in blocks) {
            when (block) {
                is MarkdownBlock.CodeBlock -> {
                    // Code block with high-contrast header & copy button
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.secondary)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = block.language.uppercase().ifEmpty { "CODE" },
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                            IconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(block.code))
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy code",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        SelectionContainer {
                            Text(
                                text = block.code,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    SelectionContainer {
                        Text(
                            text = parseInlineMarkdown(block.text),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = color,
                                lineHeight = 22.sp
                            )
                        )
                    }
                }
                is MarkdownBlock.Header -> {
                    SelectionContainer {
                        Text(
                            text = parseInlineMarkdown(block.text),
                            style = when (block.level) {
                                1 -> MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
                                2 -> MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                                else -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                            },
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

sealed class MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock()
    data class Header(val text: String, val level: Int) : MarkdownBlock()
    data class CodeBlock(val code: String, val language: String) : MarkdownBlock()
}

@Composable
fun rememberMarkdownBlocks(text: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = text.split("\n")
    var inCodeBlock = false
    var currentCode = StringBuilder()
    var currentLanguage = ""

    for (line in lines) {
        if (line.trim().startsWith("```")) {
            if (inCodeBlock) {
                // Ending code block
                blocks.add(MarkdownBlock.CodeBlock(currentCode.toString().trimEnd(), currentLanguage))
                currentCode = StringBuilder()
                inCodeBlock = false
            } else {
                // Starting code block
                inCodeBlock = true
                currentLanguage = line.trim().substring(3).trim()
            }
        } else if (inCodeBlock) {
            currentCode.append(line).append("\n")
        } else {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("# ") -> blocks.add(MarkdownBlock.Header(trimmed.substring(2), 1))
                trimmed.startsWith("## ") -> blocks.add(MarkdownBlock.Header(trimmed.substring(3), 2))
                trimmed.startsWith("### ") -> blocks.add(MarkdownBlock.Header(trimmed.substring(4), 3))
                trimmed.isNotEmpty() -> blocks.add(MarkdownBlock.Paragraph(line))
            }
        }
    }

    if (inCodeBlock) {
        blocks.add(MarkdownBlock.CodeBlock(currentCode.toString().trimEnd(), currentLanguage))
    }

    return blocks
}

private fun parseInlineMarkdown(text: String): AnnotatedString {
    return buildAnnotatedString {
        var index = 0
        while (index < text.length) {
            val nextBold = text.indexOf("**", index)
            val nextItalic = text.indexOf("*", index)
            val nextCode = text.indexOf("`", index)

            val targets = listOf(nextBold, nextItalic, nextCode).filter { it != -1 }
            if (targets.isEmpty()) {
                append(text.substring(index))
                break
            }

            val minTarget = targets.minOrNull() ?: break
            append(text.substring(index, minTarget))

            when (minTarget) {
                nextBold -> {
                    val closeBold = text.indexOf("**", minTarget + 2)
                    if (closeBold != -1) {
                        val boldText = text.substring(minTarget + 2, closeBold)
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(boldText)
                        pop()
                        index = closeBold + 2
                    } else {
                        append("**")
                        index = minTarget + 2
                    }
                }
                nextItalic -> {
                    val closeItalic = text.indexOf("*", minTarget + 1)
                    if (closeItalic != -1) {
                        val italicText = text.substring(minTarget + 1, closeItalic)
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        append(italicText)
                        pop()
                        index = closeItalic + 1
                    } else {
                        append("*")
                        index = minTarget + 1
                    }
                }
                nextCode -> {
                    val closeCode = text.indexOf("`", minTarget + 1)
                    if (closeCode != -1) {
                        val codeText = text.substring(minTarget + 1, closeCode)
                        pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color.Gray.copy(alpha = 0.15f)))
                        append(codeText)
                        pop()
                        index = closeCode + 1
                    } else {
                        append("`")
                        index = minTarget + 1
                    }
                }
            }
        }
    }
}
