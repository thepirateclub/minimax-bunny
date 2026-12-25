package ru.thepirate.bunny.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/** Текст сообщения со встроенным кодом и активными ссылками на чат. */
@Composable
internal fun InlineCodeMessageText(
    part: MessageSegment.TextPart,
    textColor: Color,
    modifier: Modifier = Modifier,
    onChatLinkClick: (String) -> Unit = {},
) {
    val codeBackground = MaterialTheme.colorScheme.tertiaryContainer
    val codeColor = MaterialTheme.colorScheme.onTertiaryContainer
    val linkColor = MaterialTheme.colorScheme.primary
    val linkClick = rememberUpdatedState(onChatLinkClick)
    val annotated = remember(part, codeBackground, codeColor, linkColor) {
        inlineCodeAnnotated(
            text = part.text,
            spans = part.codeSpans,
            codeColor = codeColor,
            codeBackground = codeBackground,
            linkSpans = part.chatLinkSpans,
            linkColor = linkColor,
            onChatLinkClick = { sessionId -> linkClick.value(sessionId) },
        )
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
    linkSpans: List<ChatLinkSpan> = emptyList(),
    linkColor: Color = Color.Unspecified,
    onChatLinkClick: (String) -> Unit = {},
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
    val linkStyle = SpanStyle(
        color = linkColor,
        fontWeight = FontWeight.Medium,
        textDecoration = TextDecoration.Underline,
    )
    linkSpans.forEachIndexed { index, span ->
        if (span.start >= 0 && span.end <= text.length && span.start < span.end) {
            addStyle(linkStyle, span.start, span.end)
            addLink(
                LinkAnnotation.Clickable(
                    tag = "chat-link-" + index + "-" + span.sessionId,
                    styles = TextLinkStyles(style = linkStyle),
                    linkInteractionListener = { _ -> onChatLinkClick(span.sessionId) },
                ),
                span.start,
                span.end,
            )
        }
    }
}
