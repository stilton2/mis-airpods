package es.kalvo.airpods.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

object Destinos {
    const val INICIO = "inicio"
    const val DETALLES = "detalles"
    const val MAPA = "mapa"
    const val DIAG = "diagnostico"
    const val PERMISOS = "permisos"
    // v1.2
    const val DOBLE_TOQUE = "doble_toque"
    const val NOMBRE = "nombre"
    const val MICRO = "micro"
    const val BATERIA = "bateria"
    const val USO = "uso"
}

@Composable
fun Navegacion(destinoInicial: String? = null) {
    val nav = rememberNavController()
    val ir: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    NavHost(nav, startDestination = if (destinoInicial == "mapa") Destinos.MAPA else Destinos.INICIO) {
        composable(Destinos.INICIO) { Inicio(ir) }
        composable(Destinos.DETALLES) { e -> Detalles(volver(nav, e), ir) }
        composable(Destinos.MAPA) { e -> MapaPantalla(volver(nav, e)) }
        composable(Destinos.DIAG) { e -> Diagnostico(volver(nav, e)) }
        composable(Destinos.PERMISOS) { e -> PermisosPantalla(volver(nav, e)) }
        composable(Destinos.DOBLE_TOQUE) { e -> DobleToquePantalla(volver(nav, e)) }
        composable(Destinos.NOMBRE) { e -> NombrePantalla(volver(nav, e)) }
        composable(Destinos.MICRO) { e -> MicroPantalla(volver(nav, e)) }
        composable(Destinos.BATERIA) { e -> BateriaPantalla(volver(nav, e)) }
        composable(Destinos.USO) { e -> UsoPantalla(volver(nav, e)) }
    }
}

private fun volver(nav: NavHostController, e: NavBackStackEntry): () -> Unit = {
    if (e.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) nav.popBackStack()
}
