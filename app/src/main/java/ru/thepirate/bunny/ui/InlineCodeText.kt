package ru.thepirate.bunny.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily

/** Текст сообщения с встроенным кодом: моноширинный шрифт и отличимая подложка без кавычек. */
@Composable
internal fun InlineCodeMessageText(
    part: MessageSegment.TextPart,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    val codeBackground = MaterialTheme.colorScheme.tertiaryContainer
    val codeColor = MaterialTheme.colorScheme.onTertiaryContainer
    val annotated = remember(part, codeBackground, codeColor) {
        inlineCodeAnnotated(part.text, part.codeSpans, codeColor, codeBackground)
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyLarge,
        color = textColor,
        modifier = modifier,
    )
}

internal fun inlineCodeAnnotated(
    text: String,
    spans: List<InlineCodeSpan>,
    codeColor: Color,
    codeBackground: Color,
): AnnotatedString = buildAnnotatedString {
    append(text)
    val codeStyle = SpanStyle(
        color = codeColor,
        background = codeBackground,
        fontFamily = FontFamily.Monospace,
    )
    spans.forEach { span ->
        if (span.start >= 0 && span.end <= text.length && span.start < span.end) {
            addStyle(codeStyle, span.start, span.end)
        }
    }
}
