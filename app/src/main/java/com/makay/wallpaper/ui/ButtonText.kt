package com.makay.wallpaper.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

/**
 * [TvActionButton] içindeki metinler: uzun etiketler taşmasın, iki satıra kadar sarsın.
 */
@Composable
fun RowScope.TvButtonLabel(
    text: String,
    fontWeight: FontWeight? = null,
    style: TextStyle? = null
) {
    Text(
        text = text,
        fontWeight = fontWeight,
        style = style ?: LocalTextStyle.current,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
    )
}
