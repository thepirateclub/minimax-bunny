package ru.thepirate.bunny.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

/** Цвета плашки встроенного кода: тёмно-коричневая в тёмной теме, тёплая светлая в светлой. */
internal data class InlineCodePillColors(
    val background: Color,
    val text: Color,
)

internal fun inlineCodePillColors(darkTheme: Boolean): InlineCodePillColors =
    if (darkTheme) {
        InlineCodePillColors(background = Color(0xFF423128), text = Color(0xFFF2E1CF))
    } else {
        InlineCodePillColors(background = Color(0xFFF2E8DC), text = Color(0xFF3B2A1E))
    }

private val InlineCodePillShape = RoundedCornerShape(7.dp)
private val InlineCodePillPadding = 5.dp
private val InlineCodePillHeight = 22.sp
private val InlineCodeFontSize = 15.sp
private val InlineCodeLineHeight = 20.sp
private const val INLINE_CODE_ID_PREFIX = "inline-code-"

/** Идентификатор встроенного фрагмента в AnnotatedString: стабилен для одного и того же диапазона. */
private fun inlineCodeId(span: InlineCodeSpan): String =
    INLINE_CODE_ID_PREFIX + span.start + "-" + span.end

/** Текст сообщения со встроенным кодом в виде пилюль и активными ссылками на чат. */
@Composable
internal fun InlineCodeMessageText(
    part: MessageSegment.TextPart,
    textColor: Color,
    modifier: Modifier = Modifier,
    onChatLinkClick: (String) -> Unit = {},
) {
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val pillColors = inlineCodePillColors(darkTheme)
    val linkColor = MaterialTheme.colorScheme.primary
    val linkClick = rememberUpdatedState(onChatLinkClick)
    val codeStyle = MaterialTheme.typography.bodyLarge.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = InlineCodeFontSize,
        lineHeight = InlineCodeLineHeight,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    )
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fallbackWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    var measuredWidthPx by remember { mutableIntStateOf(0) }
    val availablePx = if (measuredWidthPx > 0) measuredWidthPx.toFloat() else fallbackWidthPx
    val maxPillPx = (availablePx - 1f).coerceAtLeast(1f)
    val paddingPx = with(density) { InlineCodePillPadding.toPx() }
    val inlineContent = remember(part.text, part.codeSpans, codeStyle, pillColors, maxPillPx, density) {
        buildInlineCodeContent(
            text = part.text,
            spans = part.codeSpans,
            codeStyle = codeStyle,
            colors = pillColors,
            paddingPx = paddingPx,
            maxPillPx = maxPillPx,
            density = density,
            measureWidth = { code ->
                measurer.measure(
                    text = AnnotatedString(code),
                    style = codeStyle,
                    maxLines = 1,
                    softWrap = false,
                ).size.width.toFloat()
            },
        )
    }
    val annotated = remember(part, linkColor) {
        inlineCodeAnnotated(
            text = part.text,
            spans = part.codeSpans,
            linkSpans = part.chatLinkSpans,
            linkColor = linkColor,
            onChatLinkClick = { sessionId -> linkClick.value(sessionId) },
        )
    }
    val widthAwareModifier = if (part.codeSpans.isEmpty()) {
        modifier
    } else {
        modifier.observeMaxWidth { width ->
            if (width > 0 && width != measuredWidthPx) measuredWidthPx = width
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyLarge,
        color = textColor,
        inlineContent = inlineContent,
        modifier = widthAwareModifier,
    )
}

/** Сообщает ширину, доступную тексту, не растягивая его: короткое сообщение остаётся компактным. */
private fun Modifier.observeMaxWidth(onMaxWidth: (Int) -> Unit): Modifier = layout { measurable, constraints ->
    if (constraints.hasBoundedWidth) onMaxWidth(constraints.maxWidth)
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

private fun buildInlineCodeContent(
    text: String,
    spans: List<InlineCodeSpan>,
    codeStyle: TextStyle,
    colors: InlineCodePillColors,
    paddingPx: Float,
    maxPillPx: Float,
    density: androidx.compose.ui.unit.Density,
    measureWidth: (String) -> Float,
): Map<String, InlineTextContent> {
    val content = LinkedHashMap<String, InlineTextContent>()
    spans.forEach { span ->
        if (!isUsableSpan(text, span)) return@forEach
        val code = text.substring(span.start, span.end)
        val contentPx = measureWidth(code)
        val pillPx = min(contentPx + paddingPx * 2f + 1f, maxPillPx).coerceAtLeast(1f)
        val pillWidth = with(density) { pillPx.toSp() }
        content[inlineCodeId(span)] = InlineTextContent(
            Placeholder(
                width = pillWidth,
                height = InlineCodePillHeight,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
            ),
        ) {
            InlineCodePill(code = code, style = codeStyle, colors = colors)
        }
    }
    return content
}

@Composable
private fun InlineCodePill(
    code: String,
    style: TextStyle,
    colors: InlineCodePillColors,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(InlineCodePillShape)
            .background(colors.background)
            .padding(horizontal = InlineCodePillPadding),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = code,
            style = style,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Текст со встроенными фрагментами-пилюлями и активными ссылками на чат. */
internal fun inlineCodeAnnotated(
    text: String,
    spans: List<InlineCodeSpan>,
    linkSpans: List<ChatLinkSpan> = emptyList(),
    linkColor: Color = Color.Unspecified,
    onChatLinkClick: (String) -> Unit = {},
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    spans.forEach { span ->
        if (!isUsableSpan(text, span) || span.start < cursor) return@forEach
        append(text, cursor, span.start)
        appendInlineContent(inlineCodeId(span), text.substring(span.start, span.end))
        cursor = span.end
    }
    append(text, cursor, text.length)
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

private fun isUsableSpan(text: String, span: InlineCodeSpan): Boolean =
    span.start >= 0 && span.end <= text.length && span.start < span.end
