package io.legado.app.eink.designsystem.content

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * Absolute minimum font size enforced across all E-Ink text.
 *
 * On electrophoretic displays anything smaller than ~14sp loses too much
 * sharpness to be readable, so this floor is applied regardless of caller input.
 */
val MIN_FONT_SIZE: TextUnit = 14.sp

/**
 * E-Ink optimized text component built on [BasicText] (not Material Text).
 *
 * Enforces a minimum font size via a three-way fallback so callers can pass any
 * combination of an explicit [fontSize], a base [style], or neither, and the
 * rendered size is always >= [MIN_FONT_SIZE]:
 *
 *  1. explicit [fontSize] param, when specified — clamped to the floor
 *  2. otherwise [style.fontSize], when specified — clamped to the floor
 *  3. otherwise [MIN_FONT_SIZE] (the floor itself)
 *
 * [TextUnit.Unspecified] is treated correctly: it means "not provided by the
 * caller", so the next source in the chain is consulted instead of being
 * compared directly (which would wrongly clamp the sentinel value).
 *
 * @param text The text to display
 * @param modifier Modifier for the text
 * @param color Text color (defaults to onSurface from theme)
 * @param fontSize Explicit font size; clamped to [MIN_FONT_SIZE] if smaller
 * @param fontWeight Font weight override
 * @param fontFamily Font family override (e.g. a font-file backed family for
 *   per-item font previews); null keeps the base [style]'s family
 * @param textAlign Text alignment override
 * @param textDecoration Text decoration override (underline, strikethrough)
 * @param overflow How to handle text overflow
 * @param softWrap Whether to allow soft line breaks
 * @param maxLines Maximum number of lines
 * @param minLines Minimum number of lines (height floor, keeps rows aligned)
 * @param style Base text style (its fontSize is consulted when [fontSize] is unspecified)
 */
@Composable
fun EInkText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = EInkTheme.colorScheme.onSurface,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null,
    textDecoration: TextDecoration? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    style: TextStyle = EInkTheme.typography.bodyMedium
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = einkTextStyle(
            style = style,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            textAlign = textAlign,
            textDecoration = textDecoration
        ),
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines
    )
}

/**
 * [EInkText] for an [AnnotatedString] carrying inline styling (bold spans,
 * clickable links). The base style keeps the same 14sp floor as the String
 * overload; span-level overrides are the caller's responsibility.
 */
@Composable
fun EInkText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = EInkTheme.colorScheme.onSurface,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign? = null,
    textDecoration: TextDecoration? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    style: TextStyle = EInkTheme.typography.bodyMedium
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = einkTextStyle(
            style = style,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            textAlign = textAlign,
            textDecoration = textDecoration
        ),
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines
    )
}

private fun einkTextStyle(
    style: TextStyle,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight?,
    fontFamily: FontFamily?,
    textAlign: TextAlign?,
    textDecoration: TextDecoration?
): TextStyle {
    // Three-way minimum font size fallback with correct TextUnit.Unspecified handling.
    val enforcedFontSize: TextUnit = when {
        // 1. Explicit param wins when specified.
        fontSize != TextUnit.Unspecified && fontSize < MIN_FONT_SIZE -> MIN_FONT_SIZE
        fontSize != TextUnit.Unspecified -> fontSize
        // 2. Fall back to the style's size when the param was unspecified.
        style.fontSize != TextUnit.Unspecified && style.fontSize < MIN_FONT_SIZE -> MIN_FONT_SIZE
        style.fontSize != TextUnit.Unspecified -> style.fontSize
        // 3. Both unspecified — use the floor as a safe default.
        else -> MIN_FONT_SIZE
    }

    return style.copy(
        color = color,
        fontSize = enforcedFontSize,
        fontWeight = fontWeight ?: style.fontWeight,
        fontFamily = fontFamily ?: style.fontFamily,
        textAlign = textAlign ?: style.textAlign,
        textDecoration = textDecoration ?: style.textDecoration
    )
}
