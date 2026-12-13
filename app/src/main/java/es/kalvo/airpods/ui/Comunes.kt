// PLANTILLA de la skill estilo-simple-android (sacada de Copia del móvil v1.4). Cambia el paquete y el import de R.
package es.kalvo.airpods.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import es.kalvo.airpods.R

/**
 * v1.4: pieces shared by every screen. A screen = a top bar with «←» and its title, and a native grouped list
 * (Material 3 Expressive «segmented» list items: one rounded group per section, no card per section).
 */
@Composable
fun Pantalla(
    titulo: String,
    alVolver: () -> Unit,
    abajo: (@Composable () -> Unit)? = null,
    contenido: LazyListScope.() -> Unit,
) {
    val desplazar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(desplazar.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(titulo) },
                navigationIcon = {
                    IconButton(onClick = alVolver) { Icon(painterResource(R.drawable.ic_atras), contentDescription = "Volver") }
                },
                scrollBehavior = desplazar,
            )
        },
        bottomBar = { if (abajo != null) BarraAbajo(abajo) },
    ) { dentro ->
        val dir = LocalLayoutDirection.current
        LazyColumn(
            contentPadding = PaddingValues(
                start = dentro.calculateStartPadding(dir) + 16.dp,
                end = dentro.calculateEndPadding(dir) + 16.dp,
                top = dentro.calculateTopPadding() + 4.dp,
                bottom = dentro.calculateBottomPadding() + 24.dp,
            ),
            content = contenido,
        )
    }
}

/** The main action of a screen, at the bottom (thumb), over the navigation bar and the keyboard. */
@Composable
internal fun BarraAbajo(contenido: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { contenido() }
    }
}

// ---------- grouped list ----------

/** Rows of one group; each gets its rounded shape (first, middle, last) when the group is drawn. */
class Filas {
    val lista = mutableListOf<@Composable (ListItemShapes) -> Unit>()
    fun fila(f: @Composable (ListItemShapes) -> Unit) { lista += f }
}

/** A titled group of rows in a LazyColumn. Nothing is drawn if it has no rows. */
fun LazyListScope.grupo(titulo: String?, clave: String, contenido: Filas.() -> Unit) {
    val filas = Filas().apply(contenido).lista
    if (filas.isEmpty()) return
    if (titulo != null) item(key = "t-$clave") { Cabecera(titulo) }
    filas.forEachIndexed { i, f ->
        item(key = "$clave-$i") {
            Box(Modifier.padding(bottom = if (i < filas.size - 1) ListItemDefaults.SegmentedGap else 0.dp)) {
                f(ListItemDefaults.segmentedShapes(i, filas.size))
            }
        }
    }
}

/** Title of a group (it is a heading for TalkBack). */
@Composable
fun Cabecera(texto: String) {
    Text(
        texto, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
fun IconoFila(res: Int, tono: Tono = Tono.NORMAL, descripcion: String? = null) {
    Icon(painterResource(res), contentDescription = descripcion,
        tint = if (tono == Tono.NORMAL) MaterialTheme.colorScheme.onSurfaceVariant else colores(tono).fuerte)
}

@Composable
private fun Chevron() = Icon(painterResource(R.drawable.ic_derecha), contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurfaceVariant)

/** A row that opens something («›»). [punto]: a small amber dot (there is something to look at). */
@Composable
fun FilaEnlace(
    formas: ListItemShapes, titulo: String, sub: String? = null, icono: Int? = null, tono: Tono = Tono.NORMAL,
    alPulsar: () -> Unit,
) {
    SegmentedListItem(
        onClick = alPulsar, shapes = formas,
        leadingContent = icono?.let { { IconoFila(it, tono) } },
        supportingContent = sub?.let { { Text(it) } },
        trailingContent = { Chevron() },
    ) { Text(titulo) }
}

/** A row with a switch; the whole row toggles it. */
@Composable
fun FilaInterruptor(formas: ListItemShapes, titulo: String, sub: String? = null, activo: Boolean, enabled: Boolean = true,
                    alCambiar: (Boolean) -> Unit) {
    SegmentedListItem(
        checked = activo, onCheckedChange = alCambiar, shapes = formas, enabled = enabled,
        supportingContent = sub?.let { { Text(it) } },
        trailingContent = { Switch(checked = activo, onCheckedChange = null, enabled = enabled) },
    ) { Text(titulo) }
}

/** A row with a tick box in front; the whole row toggles it. */
@Composable
fun FilaCasilla(formas: ListItemShapes, titulo: String, sub: (@Composable () -> Unit)? = null, marcada: Boolean,
                enabled: Boolean = true, detras: (@Composable () -> Unit)? = null, alCambiar: (Boolean) -> Unit) {
    SegmentedListItem(
        checked = marcada, onCheckedChange = alCambiar, shapes = formas, enabled = enabled,
        leadingContent = { Checkbox(checked = marcada, onCheckedChange = null, enabled = enabled) },
        supportingContent = sub, trailingContent = detras,
    ) { Text(titulo) }
}

/** A row that only says something (no action), with an optional state icon and something at the end. */
@Composable
fun FilaInfo(formas: ListItemShapes, titulo: String, sub: String? = null, icono: Int? = null, tono: Tono = Tono.NORMAL,
             detras: (@Composable () -> Unit)? = null) {
    SegmentedListItem(
        shapes = formas,
        leadingContent = icono?.let { { IconoFila(it, tono) } },
        supportingContent = sub?.let { { Text(it) } },
        trailingContent = detras,
    ) { Text(titulo) }
}

/** A rounded block with the colour of [tono] (warning, result of an action). Icon + words, never colour alone. */
@Composable
fun Bloque(tono: Tono, texto: String, modifier: Modifier = Modifier) {
    val c = colores(tono)
    Surface(color = c.fondo, contentColor = c.sobre, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(painterResource(iconoDe(tono)), contentDescription = null, tint = c.fuerte, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(texto, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A short explanation under a group (grey, small). */
@Composable
fun Nota(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
}

// ---------- buttons (big, with the expressive shape that reacts to the press) ----------

@Composable
fun BotonPrincipal(texto: String, icono: Int? = null, enabled: Boolean = true, alPulsar: () -> Unit) {
    val alto = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = alPulsar, shapes = ButtonDefaults.shapes(), enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = alto),
        contentPadding = ButtonDefaults.contentPaddingFor(alto, hasStartIcon = icono != null),
    ) {
        if (icono != null) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(alto)))
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(alto)))
        }
        Text(texto, style = ButtonDefaults.textStyleFor(alto))
    }
}

@Composable
fun BotonSecundario(texto: String, icono: Int? = null, enabled: Boolean = true, alPulsar: () -> Unit) {
    val alto = ButtonDefaults.MediumContainerHeight
    OutlinedButton(
        onClick = alPulsar, shapes = ButtonDefaults.shapes(), enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = alto),
        contentPadding = ButtonDefaults.contentPaddingFor(alto, hasStartIcon = icono != null),
    ) {
        if (icono != null) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(alto)))
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(alto)))
        }
        Text(texto, style = ButtonDefaults.textStyleFor(alto))
    }
}

@Composable
fun BotonTexto(texto: String, modifier: Modifier = Modifier, alPulsar: () -> Unit) {
    TextButton(onClick = alPulsar, shapes = ButtonDefaults.shapes(), modifier = modifier.heightIn(min = 48.dp)) { Text(texto) }
}

// ---------- dialogs and fields ----------

/** A question with «Sí» and «No» (and an optional third answer). [texto] short: one or two sentences. */
@Composable
fun Pregunta(
    titulo: String, texto: String, si: String, alSi: () -> Unit, no: String = "Cancelar", alNo: () -> Unit,
    otro: Pair<String, () -> Unit>? = null,
) {
    AlertDialog(
        onDismissRequest = alNo,
        title = { Text(titulo) },
        text = { Text(texto) },
        // unslopovich: three long Spanish answers do not fit side by side: then they go one under the other, the main one first.
        confirmButton = {
            if (otro == null) TextButton(onClick = alSi) { Text(si) }
            else Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = alSi) { Text(si) }
                TextButton(onClick = otro.second) { Text(otro.first) }
                TextButton(onClick = alNo) { Text(no) }
            }
        },
        dismissButton = if (otro != null) null else { { TextButton(onClick = alNo) { Text(no) } } },
    )
}

/** An outlined text field. [clave]: hidden, with an eye button to show it. */
@Composable
fun Campo(
    valor: String, alCambiar: (String) -> Unit, etiqueta: String, modifier: Modifier = Modifier,
    clave: Boolean = false, error: String? = null, ayuda: String? = null, teclado: KeyboardType = KeyboardType.Text,
) {
    var ver by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = valor, onValueChange = alCambiar, label = { Text(etiqueta) }, singleLine = true,
        isError = error != null,
        supportingText = (error ?: ayuda)?.let { { Text(it) } },
        visualTransformation = if (clave && !ver) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (clave) KeyboardType.Password else teclado),
        trailingIcon = if (!clave) null else {
            {
                IconButton(onClick = { ver = !ver }) {
                    Icon(painterResource(if (ver) R.drawable.ic_ocultar else R.drawable.ic_ver),
                        contentDescription = if (ver) "Ocultar" else "Mostrar")
                }
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

/** Space between blocks inside a list. */
@Composable
fun Hueco(alto: Int = 12) = Spacer(Modifier.height(alto.dp))
