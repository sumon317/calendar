package com.sumon.calendar.ui.common

import android.text.Spannable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import android.text.util.Linkify
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

private val HTML_TAG = Regex("<[a-zA-Z][^>]*>")

/**
 * Renders a description as styled text with working web, phone and email
 * links. Descriptions that carry HTML (common for synced events) keep their
 * bold / italic / underline / strike-through styling; plain text is only
 * linkified. [onOpen] receives the link target when the user taps one.
 */
fun richText(description: String, linkColor: Color, onOpen: ((String) -> Unit)? = null): AnnotatedString {
    val spanned: Spanned? = if (HTML_TAG.containsMatchIn(description)) {
        runCatching { android.text.Html.fromHtml(description, android.text.Html.FROM_HTML_MODE_LEGACY) }.getOrNull()
            ?.let { html ->
                // Phone numbers and addresses inside HTML stay tappable too.
                (html as? Spannable)?.also { runCatching { Linkify.addLinks(it, Linkify.ALL) } } ?: html
            }
    } else {
        SpannableString(description).also { Linkify.addLinks(it, Linkify.ALL) }
    }
    return spanned?.toAnnotatedString(linkColor, onOpen) ?: AnnotatedString(description)
}

/** Copies the styling spans of a [Spanned] into an [AnnotatedString]. */
fun Spanned.toAnnotatedString(linkColor: Color, onOpen: ((String) -> Unit)? = null): AnnotatedString = buildAnnotatedString {
    append(this@toAnnotatedString.toString())

    fun <T : Any> spans(type: Class<T>): Array<T> = getSpans(0, length, type)

    val linkStyle = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
    val listener = onOpen?.let { open -> LinkInteractionListener { link -> open((link as LinkAnnotation.Url).url) } }
    spans(URLSpan::class.java).forEach { span ->
        addLink(
            LinkAnnotation.Url(span.url, TextLinkStyles(style = linkStyle), listener),
            getSpanStart(span),
            getSpanEnd(span),
        )
    }
    spans(StyleSpan::class.java).forEach { span ->
        val bold = span.style == android.graphics.Typeface.BOLD || span.style == android.graphics.Typeface.BOLD_ITALIC
        val italic = span.style == android.graphics.Typeface.ITALIC || span.style == android.graphics.Typeface.BOLD_ITALIC
        addStyle(
            SpanStyle(
                fontWeight = if (bold) FontWeight.Bold else null,
                fontStyle = if (italic) FontStyle.Italic else null,
            ),
            getSpanStart(span),
            getSpanEnd(span),
        )
    }
    spans(UnderlineSpan::class.java).forEach { span ->
        addStyle(SpanStyle(textDecoration = TextDecoration.Underline), getSpanStart(span), getSpanEnd(span))
    }
    spans(StrikethroughSpan::class.java).forEach { span ->
        addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), getSpanStart(span), getSpanEnd(span))
    }
    spans(ForegroundColorSpan::class.java).forEach { span ->
        addStyle(SpanStyle(color = Color(span.foregroundColor)), getSpanStart(span), getSpanEnd(span))
    }
    spans(BackgroundColorSpan::class.java).forEach { span ->
        addStyle(SpanStyle(background = Color(span.backgroundColor)), getSpanStart(span), getSpanEnd(span))
    }
}

/** Whether [text] contains at least one web, phone or email link. */
fun containsLink(text: String): Boolean =
    Regex("https?://\\S+|\\S+@\\S+\\.\\S+|(?<!\\w)(\\+?\\d[\\d\\s().-]{7,}\\d)(?!\\w)").containsMatchIn(text)

/** The first http(s) URL in [text], without trailing punctuation. */
fun firstWebUrl(text: String?): String? =
    text?.let { Regex("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+").find(it)?.value }?.trimEnd('.', ',', ')', ']')
