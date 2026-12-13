package es.kalvo.airpods.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Una opción de una hoja: [id] lo que se guarda, [texto] lo que se ve, [sub] una línea gris opcional. */
data class OpcionHoja(val id: String, val texto: String, val sub: String? = null)

/** Hoja de abajo para elegir una opción (tareas cortas, skill estilo-simple-android). Se cierra al elegir. */
@Composable
fun HojaElegir(titulo: String, opciones: List<OpcionHoja>, elegida: String?, alElegir: (String) -> Unit, alCerrar: () -> Unit) {
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = opciones.size > 6)
    ModalBottomSheet(onDismissRequest = alCerrar, sheetState = estado) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp))
            LazyColumn {
                items(opciones, key = { it.id }) { o ->
                    ListItem(
                        supportingContent = o.sub?.let { { Text(it) } },
                        leadingContent = { RadioButton(selected = o.id == elegida, onClick = null) },
                        modifier = Modifier.selectable(selected = o.id == elegida, role = Role.RadioButton) { alElegir(o.id) }
                            .padding(horizontal = 8.dp),
                    ) { Text(o.texto) }
                }
            }
        }
    }
}
