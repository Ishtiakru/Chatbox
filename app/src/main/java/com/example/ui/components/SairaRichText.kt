package com.example.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.example.ui.theme.ChatboxPrimary
import com.example.util.SairaLinks

/**
 * Saira's answer text: links are tappable (they open the site / its app directly, never an
 * error), **bold** is rendered, and — inside a SelectionContainer — any part can be selected
 * and copied.
 */
@Composable
fun SairaRichText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    linkColor: Color = ChatboxPrimary,
    style: TextStyle = MaterialTheme.typography.bodyMedium
) {
    val context = LocalContext.current
    val annotated = remember(text, linkColor) {
        buildAnnotatedString {
            for (piece in SairaLinks.split(text)) {
                val url = piece.url
                when {
                    url != null -> withLink(
                        LinkAnnotation.Clickable(
                            tag = url,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        ) { SairaLinks.open(context, url) }
                    ) { append(piece.text) }
                    piece.bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(piece.text) }
                    else -> append(piece.text)
                }
            }
        }
    }
    androidx.compose.material3.Text(text = annotated, color = color, style = style, modifier = modifier)
}
