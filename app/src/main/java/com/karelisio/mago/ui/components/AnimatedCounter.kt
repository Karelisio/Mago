package com.karelisio.mago.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import com.karelisio.mago.ui.theme.LocalAnimationsEnabled
import com.karelisio.mago.ui.theme.countDirection
import com.karelisio.mago.ui.theme.digitsFromRight

/**
 * Nombre dont chaque chiffre qui change glisse verticalement : vers le haut
 * quand le compte augmente, vers le bas quand il baisse. Lu « tel quel » par
 * TalkBack. Texte simple si les animations sont désactivées.
 */
@Composable
fun AnimatedCounter(
    count: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified
) {
    val semantics = modifier.clearAndSetSemantics { contentDescription = count.toString() }
    if (!LocalAnimationsEnabled.current) {
        Text(count.toString(), style = style, color = color, modifier = semantics)
        return
    }
    // Chiffres à chasse fixe : la largeur ne saute pas d'un chiffre à l'autre.
    val digitStyle = remember(style) { style.copy(fontFeatureSettings = "tnum") }
    // [dernier compte, dernier sens] : le sens ne change qu'avec le compte
    // (une recomposition sans changement garde le sens de l'animation en cours).
    val last = remember { intArrayOf(count, 1) }
    if (last[0] != count) {
        last[1] = countDirection(last[0], count)
        last[0] = count
    }
    val up = last[1] >= 0
    Row(semantics) {
        digitsFromRight(count).forEach { (position, digit) ->
            key(position) {
                AnimatedContent(
                    targetState = digit,
                    transitionSpec = {
                        (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                            (slideOutVertically { if (up) -it else it } + fadeOut()) using SizeTransform(clip = false)
                    },
                    label = "digit"
                ) { char ->
                    Text(char.toString(), style = digitStyle, color = color)
                }
            }
        }
    }
}
