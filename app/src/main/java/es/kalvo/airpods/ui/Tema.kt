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
 * v1.1 (S-AB): colores de CAPod (tema «azul» por defecto, `common/theming/CapodColorsBlue.kt`, GPL-3.0),
 * para que Inicio se parezca a CAPod: fondo oscuro, tarjetas con tinte azul, etiquetas amarillas (secondaryContainer).
 * Sigue el modo claro/oscuro del móvil; movimiento y formas de Material 3 Expressive (skill estilo-simple-android).
 */
private val CapodOscuro = darkColorScheme(
    primary = Color(0xFF3F7AFF), onPrimary = Color(0xFF002A78), primaryContainer = Color(0xFF003EA7), onPrimaryContainer = Color(0xFFDAE2FF),
    secondary = Color(0xFFE9C426), onSecondary = Color(0xFF3B2F00), secondaryContainer = Color(0xFF564500), onSecondaryContainer = Color(0xFFFFE16C),
    tertiary = Color(0xFF33E286), onTertiary = Color(0xFF00391B), tertiaryContainer = Color(0xFF005229), onTertiaryContainer = Color(0xFF5CFFA0),
    error = Color(0xFFFFB4A9), onError = Color(0xFF680003), errorContainer = Color(0xFF930006), onErrorContainer = Color(0xFFFFDAD4),
    background = Color(0xFF1B1B1F), onBackground = Color(0xFFE3E1E6), surface = Color(0xFF1B1B1F), onSurface = Color(0xFFE3E1E6),
    surfaceVariant = Color(0xFF44464E), onSurfaceVariant = Color(0xFFC6C6D0), outline = Color(0xFF8F909A), outlineVariant = Color(0xFF45464F),
    inverseSurface = Color(0xFFE3E1E6), inverseOnSurface = Color(0xFF1B1B1F), inversePrimary = Color(0xFF0054D9), scrim = Color(0xFF000000),
    surfaceDim = Color(0xFF131316), surfaceBright = Color(0xFF39393C), surfaceContainerLowest = Color(0xFF0D0E11),
    surfaceContainerLow = Color(0xFF1F1F23), surfaceContainer = Color(0xFF1F1F23), surfaceContainerHigh = Color(0xFF292A2D),
    surfaceContainerHighest = Color(0xFF343438), surfaceTint = Color(0xFF3F7AFF),
)

private val CapodClaro = lightColorScheme(
    primary = Color(0xFF3F7AFF), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFDAE2FF), onPrimaryContainer = Color(0xFF00174B),
    secondary = Color(0xFF715C00), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFFFE16C), onSecondaryContainer = Color(0xFF231B00),
    tertiary = Color(0xFF006D39), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFF5CFFA0), onTertiaryContainer = Color(0xFF00210D),
    error = Color(0xFFBA1B1B), onError = Color(0xFFFFFFFF), errorContainer = Color(0xFFFFDAD4), onErrorContainer = Color(0xFF410001),
    background = Color(0xFFFEFBFF), onBackground = Color(0xFF1B1B1F), surface = Color(0xFFFEFBFF), onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFE2E2EC), onSurfaceVariant = Color(0xFF44464E), outline = Color(0xFF75767F), outlineVariant = Color(0xFFC5C6D0),
    inverseSurface = Color(0xFF303033), inverseOnSurface = Color(0xFFF2F0F5), inversePrimary = Color(0xFFB1C5FF), scrim = Color(0xFF000000),
    surfaceDim = Color(0xFFDBD9DD), surfaceBright = Color(0xFFFBF8FD), surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F3F7), surfaceContainer = Color(0xFFEFEDF1), surfaceContainerHigh = Color(0xFFE9E7EC),
    surfaceContainerHighest = Color(0xFFE4E2E6), surfaceTint = Color(0xFF3F7AFF),
)

@Composable
fun Tema(contenido: @Composable () -> Unit) {
    val colores = if (isSystemInDarkTheme()) CapodOscuro else CapodClaro
    MaterialExpressiveTheme(colorScheme = colores, motionScheme = MotionScheme.expressive(), content = contenido)
}

/** Colores de nivel de batería de CAPod (`BatteryColors.kt`): naranja de aviso fijo; crítico = error; bien = primario. */
@Composable
fun colorPila(pc: Int): Color = when {
    pc < 0 -> MaterialTheme.colorScheme.surfaceVariant
    pc < 15 -> MaterialTheme.colorScheme.error
    pc <= 30 -> if (isSystemInDarkTheme()) Color(0xFFFFA726) else Color(0xFF874400)
    else -> MaterialTheme.colorScheme.primary
}

@Composable
fun colorTextoPila(pc: Int): Color = when {
    pc in 0 until 15 -> MaterialTheme.colorScheme.error
    pc in 15..30 -> if (isSystemInDarkTheme()) Color(0xFFFFCC80) else Color(0xFF522300)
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
