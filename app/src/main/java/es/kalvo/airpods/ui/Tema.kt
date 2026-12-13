// PLANTILLA de la skill estilo-simple-android (sacada de Copia del móvil v1.4). Cambia el paquete y el import de R.
package es.kalvo.airpods.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import es.kalvo.airpods.R

/**
 * v1.4: colores propios de Mis AirPods (verde azulado, como el icono), ya no los de CAPod. Sigue el modo claro/oscuro
 * del móvil; movimiento y formas de Material 3 Expressive (skill estilo-simple-android).
 */
private val Oscuro = darkColorScheme(
    primary = Color(0xFF80D5CE), onPrimary = Color(0xFF003734), primaryContainer = Color(0xFF00504C), onPrimaryContainer = Color(0xFF9DF2EA),
    secondary = Color(0xFFB0CCC8), onSecondary = Color(0xFF1C3532), secondaryContainer = Color(0xFF324B48), onSecondaryContainer = Color(0xFFCCE8E4),
    tertiary = Color(0xFFAECAE6), onTertiary = Color(0xFF16334A), tertiaryContainer = Color(0xFF2E4A62), onTertiaryContainer = Color(0xFFCCE5FF),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1514), onBackground = Color(0xFFDDE4E2), surface = Color(0xFF0E1514), onSurface = Color(0xFFDDE4E2),
    surfaceVariant = Color(0xFF3F4947), onSurfaceVariant = Color(0xFFBEC9C6), outline = Color(0xFF889391), outlineVariant = Color(0xFF3F4947),
    inverseSurface = Color(0xFFDDE4E2), inverseOnSurface = Color(0xFF2B3231), inversePrimary = Color(0xFF006A65), scrim = Color(0xFF000000),
    surfaceDim = Color(0xFF0E1514), surfaceBright = Color(0xFF343B3A), surfaceContainerLowest = Color(0xFF09100F),
    surfaceContainerLow = Color(0xFF161D1C), surfaceContainer = Color(0xFF1A2120), surfaceContainerHigh = Color(0xFF252B2A),
    surfaceContainerHighest = Color(0xFF303635), surfaceTint = Color(0xFF80D5CE),
)

private val Claro = lightColorScheme(
    primary = Color(0xFF006A65), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFF9DF2EA), onPrimaryContainer = Color(0xFF00201E),
    secondary = Color(0xFF4A6360), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFCCE8E4), onSecondaryContainer = Color(0xFF051F1D),
    tertiary = Color(0xFF46617A), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFCCE5FF), onTertiaryContainer = Color(0xFF001E31),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF4FBF9), onBackground = Color(0xFF161D1C), surface = Color(0xFFF4FBF9), onSurface = Color(0xFF161D1C),
    surfaceVariant = Color(0xFFDAE5E2), onSurfaceVariant = Color(0xFF3F4947), outline = Color(0xFF6F7977), outlineVariant = Color(0xFFBEC9C6),
    inverseSurface = Color(0xFF2B3231), inverseOnSurface = Color(0xFFECF2F0), inversePrimary = Color(0xFF80D5CE), scrim = Color(0xFF000000),
    surfaceDim = Color(0xFFD5DBDA), surfaceBright = Color(0xFFF4FBF9), surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF5F3), surfaceContainer = Color(0xFFE9EFED), surfaceContainerHigh = Color(0xFFE3EAE8),
    surfaceContainerHighest = Color(0xFFDDE4E2), surfaceTint = Color(0xFF006A65),
)

@Composable
fun Tema(contenido: @Composable () -> Unit) {
    val colores = if (isSystemInDarkTheme()) Oscuro else Claro
    MaterialExpressiveTheme(colorScheme = colores, motionScheme = MotionScheme.expressive(), content = contenido)
}

/**
 * v1.4: color del aro de batería, propio y como el widget de baterías del iPhone: verde, y rojo por debajo del 20 %
 * (el umbral del aviso de batería baja). El mismo criterio usa el widget (res/values/colors.xml y values-night).
 */
@Composable
fun colorPila(pc: Int): Color = when {
    pc < 0 -> MaterialTheme.colorScheme.surfaceVariant
    pc < es.kalvo.airpods.AvisosBateria.UMBRAL -> MaterialTheme.colorScheme.error
    else -> colores(Tono.OK).fuerte
}

@Composable
fun colorTextoPila(pc: Int): Color = when {
    pc in 0 until es.kalvo.airpods.AvisosBateria.UMBRAL -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurface
}

/** State of something: its colour and icon. Never colour alone: every state also has its icon and its words. */
enum class Tono { NORMAL, OK, AVISO, ERROR }

/** [fuerte]: icons and figures; [fondo]: the block behind; [sobre]: text on that block. */
data class ColoresTono(val fuerte: Color, val fondo: Color, val sobre: Color)

/** Green and amber are ours (same values as v1.3.2); error and neutral come from the theme. */
@Composable
fun colores(t: Tono): ColoresTono {
    val cs = MaterialTheme.colorScheme
    val oscuro = isSystemInDarkTheme()
    return when (t) {
        Tono.NORMAL -> ColoresTono(cs.primary, cs.surfaceContainerHighest, cs.onSurface)
        Tono.OK -> if (oscuro) ColoresTono(Color(0xFF86D08F), Color(0xFF1E3622), Color(0xFFC8EECB))
            else ColoresTono(Color(0xFF2E7D32), Color(0xFFDCF2DD), Color(0xFF0E3A15))
        Tono.AVISO -> if (oscuro) ColoresTono(Color(0xFFF0C04E), Color(0xFF3A2E10), Color(0xFFFFE5A3))
            else ColoresTono(Color(0xFF8F5F00), Color(0xFFFFEFC7), Color(0xFF3B2900))
        Tono.ERROR -> ColoresTono(cs.error, cs.errorContainer, cs.onErrorContainer)
    }
}

fun iconoDe(t: Tono) = when (t) {
    Tono.NORMAL -> R.drawable.ic_info
    Tono.OK -> R.drawable.ic_ok
    Tono.AVISO -> R.drawable.ic_aviso
    Tono.ERROR -> R.drawable.ic_error
}
