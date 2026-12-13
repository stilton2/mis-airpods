package es.kalvo.airpods

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import es.kalvo.airpods.ui.Navegacion
import es.kalvo.airpods.ui.Tema

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val destino = intent?.getStringExtra("destino")
        setContent { Tema { Navegacion(destino) } }
    }

    override fun onResume() {
        super.onResume()
        // Se asegura de que el escaneo y la actividad estan en marcha cada vez que abres la app.
        Thread { Escaneo.arrancarTodo(applicationContext) }.start()
        Cambios.avisar()
    }
}
