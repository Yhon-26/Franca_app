package com.grafito.finanzas.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.grafito.finanzas.R
import com.grafito.finanzas.ui.theme.francaDarkAppearance

internal data class FrancaIdentityColors(val background: Color, val ink: Color, val tagline: Color)

private val lightIdentity = FrancaIdentityColors(Color.White, Color(0xFF0A0A0C), Color(0xFF535354))
private val darkIdentity = FrancaIdentityColors(Color(0xFF0A0A0C), Color.White, Color(0xFFB6B6B6))

internal val MaterialTheme.francaIdentity: FrancaIdentityColors
    @Composable get() = if (francaDarkAppearance) darkIdentity else lightIdentity

@Composable
internal fun FrancaBrand() {
    val name = stringResource(R.string.app_name)
    val ink = ColorFilter.tint(MaterialTheme.francaIdentity.ink)
    BoxWithConstraints(Modifier.clearAndSetSemantics { contentDescription = name }) {
        val markSize = if (maxWidth < 140.dp) 32.dp else 40.dp
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(markSize)) {
                Image(painterResource(R.drawable.franca_symbol_strokes), contentDescription = null,
                    modifier = Modifier.matchParentSize(), colorFilter = ink)
                Image(painterResource(R.drawable.franca_symbol_knots), contentDescription = null,
                    modifier = Modifier.matchParentSize())
            }
            if (this@BoxWithConstraints.maxWidth >= 110.dp) Image(
                painter = painterResource(R.drawable.franca_wordmark),
                contentDescription = null,
                modifier = Modifier.width(104.dp).aspectRatio(3.398f),
                colorFilter = ink
            )
        }
    }
}
