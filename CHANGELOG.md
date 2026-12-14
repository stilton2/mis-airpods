# Mis AirPods — cambios

## 1.0 (versionCode 1, 2026-12-10, S-AA)
App nueva. Paquete `es.kalvo.airpods`. Estilo simple (Compose + Material 3 Expressive, nivel «con información»).
- `Apple.kt`: decodificador de anuncios «proximity pairing» (batería izq/der/caja, carga, en caja, en oreja, tapa, modelo, izquierda/derecha invertida).
- `Logica.kt`: decisiones puras (sitio de la caja al sacar/guardar, vehículo→andar «aquí aparcaste», desconexión, avisos de batería sin repetir).
- `Escaneo.kt` + `Receptores.kt`: escaneo BLE con filtro de fabricante y PendingIntent (sigue con la app cerrada); Activity Recognition Transition; conexión/desconexión ACL; arranque.
- `Motor.kt`, `Ubicacion.kt`, `Almacen.kt` (SQLite: sitios 7 días + registro), `Avisos.kt` (notificaciones y ventanita), `Widget.kt`.
- Pantallas: Inicio, Detalles, Mapa (osmdroid), Diagnóstico, Permisos.
- Pruebas unitarias: `LogicaTest` (22).

## 1.1 (versionCode 2, 2026-12-11, S-AB)
Lectura como CAPod (d4rken-org/capod, GPL-3.0: ver `LICENSE`) y pantalla principal con su aspecto.
- **Nuevo `Aap.kt` + `AapConexion.kt`**: con los AirPods conectados al móvil, conexión directa por Bluetooth clásico
  (protocolo AAP, L2CAP PSM 0x1001): saludo, filtro de notificaciones ×2, InitExt; lee batería al 1 % (izq/der/caja y carga),
  dentro de la caja / en la oreja (0x06) y qué auricular lleva el micrófono (0x08). Reintentos 3-3-3-5-5-10-10 s como CAPod.
- **Nuevo `l2cap/`**: `Socket.kt` (API pública de Android 17 o método oculto `createInsecureL2capSocket`) y el truco de API
  oculta copiado de CAPod (`HiddenApiBypass.kt`, `ArtMirror.kt`, `NeverCall.java`).
- **Nuevo `Vigia.kt`**: servicio en primer plano (tipo «dispositivo conectado») mientras los AirPods están conectados:
  mantiene la conexión AAP y un escaneo BLE rápido; notificación fija con la batería. Arranca al conectar los AirPods
  (o al abrir la app si ya lo están) y se para al desconectar.
- **`Escaneo.kt`**: filtro BLE y ajustes de CAPod (`07 19…` con máscara `01 01…`, «sticky/aggressive», máx. anuncios,
  entrega por tandas si el chip la hace). Sin filtro si el chip no filtra por hardware (como CAPod).
- **`Apple.kt`**: bits corregidos según CAPod (v1.0 tenía izquierda/derecha al revés en pilas y carga; tapa solo cuando
  la emite un auricular de dentro). Nuevos campos en `Pods`: `mic`, `tapaSabida`, `fuente` (BLE/AAP); guardados en `Almacen.kt`.
- **`Motor.kt`**: mezcla AAP (manda) y BLE (tapa y señal), como `PodDevice.kt` de CAPod. Ventanita también con la primera
  batería por AAP tras conectar si hay un auricular en la caja.
- **`Logica.kt`**: `Estimacion` (tiempo de música restante, «Cargando · 8m», cargas que quedan en la caja) con los datos de CAPod.
- **Inicio** (`ui/Inicio.kt`, `ui/Tema.kt`): aspecto de CAPod (tarjeta «Mis auriculares», aros, etiquetas amarillas, caja con
  barra, tema azul de CAPod) + tarjeta nuestra «Dónde está la caja» con mapa pequeño y «Cómo llegar» (`ui/Mapa.kt` `MapaPequeno`).
  Dibujos de AirPods de CAPod en `res/drawable-*/capod_airpods_*.png`; iconos `ic_rayo/ic_mic/ic_oreja/ic_rejilla` (Material Icons).
- **Diagnóstico**: estado de la conexión AAP, últimos 60 paquetes crudos (→ salen, ← entran) con su lectura, «Conectar ahora»,
  escaneo con filtro de CAPod o «Sin filtro», si el chip filtra/entrega por tandas. «Copiar todo» lo incluye.
- **Permisos**: opcional «Sin límite de batería». Manifiesto: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`,
  `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, servicio `.Vigia`.
- Pruebas: `LogicaTest` (decodificador al criterio de CAPod), nuevas `AppleCapodTest` (anuncios reales de las pruebas de CAPod)
  y `AapTest` (paquetes AAP reales de las pruebas de CAPod + estimaciones).
- `LICENSE` (obra derivada de CAPod, GPL-3.0) y `README.md`.

## 1.2 (versionCode 3, 2026-12-11, S-AC)
Lista de mejoras v1.2. Inicio no cambia (aspecto de CAPod); lo nuevo va en Detalles y pantallas propias (skill estilo-simple-android).
- **Doble toque** (`Aap.kt`, `Ajustes.kt`, `ui/DobleToque.kt`): lee el ajuste que mandan los AirPods al conectar
  (0x0C «Double Tap Mode» o 0x04 básico) y lo cambia por auricular: asistente, reproducir/pausar, siguiente, anterior, nada.
  Valores del disector de Wireshark (1 Siri, 2 play/pausa, 3 siguiente, 4 anterior, 0x7F nada); el orden de los dos bytes es
  supuesto (como 0x16 en LibrePods: primero el derecho). Interruptor «al revés» en Diagnóstico. CAPod no tiene esto para AirPods 2.
- **Doble toque sin música → asistente** (`Botones.kt`, `Lanzador`): sesión multimedia propia que solo recibe los botones
  cuando no suena nada (tras 15 s de silencio suena 0,3 s de silencio para ser «la última app»), y a la vez reclama el doble
  toque por AAP (ajuste 0x39, como CAPod en los modelos con tallo) por si los AirPods 2 mandan la pulsación con el auricular.
  Acción elegible (asistente de voz del móvil, apps que responden a VOICE_COMMAND/ASSIST, Gemini, cualquier app, seguir con la
  música, nada), distinta por auricular si se sabe cuál. Abre con «mostrar encima»; si Android lo bloquea, notificación.
- **Nombre** (`Ajustes.cambiarNombre`, `ui/NombreYMicro.kt`): mensaje AAP 0x1A (formato de CAPod); lee el nombre del mensaje
  0x1D; intenta también el alias del Bluetooth del móvil. La app reconoce los AirPods también por su dirección (`Escaneo.esNuestros`).
- **Gráfica de batería** (`Historial.kt`, `ui/Historiales.kt`): tabla `pilas` nueva (base v2, 60 días), gráfica de 1/3/7 días
  (izq., der., caja), cuánto dura cada carga, desgaste frente a nuevos (5 h) y tendencia de las 2 últimas semanas.
- **Te dejas la caja** en cualquier sitio (`CajaOlvidada.kt`, `Seguimiento.kt`): con un auricular puesto, ubicación cada minuto
  (gasto equilibrado); si te alejas > 100 m (descontando el error del GPS) del último sitio de la caja durante 1 min, un aviso por sitio.
  No en vehículo (actividad o > 25 km/h), no si ya avisó «se quedó en el coche».
- **Decir quién llama** (`Llamadas.kt`, `QuienLlama`): al sonar una llamada y con un auricular puesto, voz del sistema en español:
  nombre de la agenda o «Número no agregado: 6 0 0, …». Permisos pedidos al encenderlo. Canal de la voz y «Probar la voz» en Diagnóstico.
- **Tiempo de uso** (`Uso.kt`, `ui/Historiales.kt`): tabla `uso`; horas por día (7 días) y aviso de muchas horas seguidas
  (por defecto 2 h; quitárselos < 3 min no corta).
- **Probar micrófono** (`Microfono.kt`, `ui/NombreYMicro.kt`): graba 5 s por el Bluetooth de llamada, escuchar, nivel y qué
  auricular lleva el micrófono (AAP 0x08) y cuáles están puestos.
- `AapConexion`: `mandar()` (escribir con la sesión lista), ajustes recibidos en memoria, nombre, pulsaciones.
- Diagnóstico: ajustes crudos de los AirPods, «al revés», «reclamar 0x39», estado del doble toque y de la vigilancia, voz.
- Manifiesto: `READ_PHONE_STATE`, `READ_CALL_LOG`, `READ_CONTACTS`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`; consultas de apps de asistente y del menú de apps.
- Pruebas nuevas: `AapAjustesTest` (12), `CajaUsoLlamadaTest` (11), `HistorialTest` (7). Total 64.

## 1.3 (versionCode 4, 2026-12-11, S-AD)
Fallos de la v1.2 en el día a día (2026-12-11). Inicio no cambia.
- **Conexión directa (AAP): no es un fallo de la app, es el móvil.** El S24 (One UI 8, Android 16, `BP4A.251205.006.S921BXXSHDZI1`,
  parche 2026-09-05) no tiene el arreglo de Bluetooth de Google (marzo 2026) que hace falta para hablar con los AirPods por
  L2CAP; según el registro de compatibilidad de CAPod (issue #538), en Samsung llega con One UI 9 (Android 17). Comprobado en el
  historial de Bluetooth del móvil: 45 intentos (v1.1 anoche y v1.2 hoy), 0 conectados, todos «read failed … ret: -1» a los 5 s.
  `AapConexion.kt`: lo detecta solo (todos los intentos fallan al abrir la conexión) y lo guarda con la huella del sistema
  (`Estado.aapSinSoporte` = `Build.FINGERPRINT`); desde entonces 1 intento por conexión; si el sistema se actualiza, vuelve a
  intentar con todos los reintentos. Espera 3 s tras conectar antes del primer intento. Registro de cada intento, fase en la que
  falla (crear/conectar/saludar/leer), tiempo y error con su causa.
- **Doble toque y nombre** (`ui/DobleToque.kt`, `ui/NombreYMicro.kt`, `ui/Detalles.kt`): sin conexión directa la pantalla lo dice
  en llano («Tu móvil aún no deja leer ni cambiar el doble toque. Llegará con One UI 9 (Android 17)»), quita el botón de guardar,
  enseña lo de fábrica como supuesto («Siguiente canción», según Apple para AirPods 2) y lo último que se vio mandar al doble
  toque con nada sonando (`Estado.dtVisto`, desde `Botones.alTecla`). Para cambiarlo hoy: iPhone/iPad/Mac. Nombre: cómo cambiarlo
  solo en este móvil desde Ajustes > Bluetooth.
- **Izquierdo/derecho y AirPods ajenos** (`Logica.elegir`, `Motor.anuncios`, `Apple.kt`): el decodificador BLE ya era igual que
  CAPod y OpenPods (se ha vuelto a comprobar). Lo que se vio al revés venía de **mezclar anuncios de otros AirPods**: en el registro
  había unos AirPods Pro 2 USB-C (0x2420) y otros 0x2720 ajenos. Ahora: solo el modelo elegido (`Estado.modeloBle`, 0x0F20); si el
  chip da la dirección de los AirPods emparejados, esos ganan siempre; si no, la app se «pega» a la dirección del último elegido
  (2 min; los AirPods la cambian cada ~15 min) y solo cambia a otros si están 15 dB más cerca y muy fuertes; uno nuevo necesita
  señal ≥ -70. `Pods.dir` nuevo (no se guarda). `Aap.aplicar`: sin saber el principal ya no supone el izquierdo: usa lo que diga el
  paquete o el micrófono del último dato (`Aap.principalIzquierdo`).
- **Decir quién llama** (`Llamadas.kt`, nuevo `Tono.kt`): mientras habla silencia el tono (`adjustStreamVolume(STREAM_RING,
  ADJUST_MUTE)`, sin permisos ni «No molestar») y lo devuelve como estaba al acabar, al descolgar, al colgar, si falla la voz o a
  los 25 s. Cómo estaba se guarda en disco antes de tocar nada (`Estado.tonoSilenciado/tonoModoAntes/tonoVolAntes`) y se devuelve
  al arrancar si la app se cerró a mitad. Lo dice 2 veces si sigue sonando. Solo si el tono sonaba (modo normal y volumen > 0).
- **Ubicación solo con los cascos conectados** (`Escaneo.kt`, `Receptores.kt`, `Vigia.kt`, `Ubicacion.kt`): el escaneo BLE de fondo
  (PendingIntent) ya no está siempre puesto (solo de reserva si el servicio no arranca, y se quita al desconectar; al instalar se
  quitó también el de la v1.0 que seguía registrado); el reconocimiento de actividad arranca con el servicio (AirPods conectados)
  y se para al desconectar, al arrancar el móvil y al abrir la app si no están conectados. Única excepción: si la caja se quedó en
  el vehículo, sigue como mucho 2 h para el aviso «se quedó en el coche» (`Estado.actividadHasta`, `Logica.seguirActividad`).
  La foto de «aquí se desconectaron» sigue, una sola ubicación y ahora «equilibrada» (antes alta precisión).
  Manifiesto: `BLUETOOTH_SCAN` con `usesPermissionFlags="neverForLocation"` (como CAPod).
- **Registro** (`Registro.kt` nuevo, `Rastro`): `adb logcat -s MisAirPods`. Todo lo del registro de la app sale también ahí, más
  cada intento AAP, paquetes AAP resumidos, escaneos, actividad, ubicación y llamada (sin números ni nombres).
- Diagnóstico: «Este móvil no deja la conexión directa», qué anuncios se leen (modelo, ajenos descartados, dirección reconocida),
  estado de escaneo/actividad; en «Anuncios en vivo» marca «otro modelo: se ignora» y «SON LOS TUYOS (dirección)».
  «Conectar ahora» vuelve a probar con todos los reintentos.
- Pruebas nuevas: `V13Test` (16). Total 80, 0 fallos.

## 1.3.1 (versionCode 5, 2026-12-11, maestra)
- **Doble toque sin música → Gemini escuchando** (`Botones.intent`): «Asistente de voz del móvil» manda `VOICE_COMMAND` al
  paquete de Google (antes Android preguntaba Google / Home Assistant). Las opciones `act:` abren por paquete y no por pantalla
  exacta (Google guardaba `HandsFreeActivity`, que se cierra sola; con solo el paquete abre `FloatyActivity` = Gemini).

## 1.4 (versionCode 6, 2026-12-13, S-AF)
Desde esta versión el código es público (GPL-3.0). Diseño propio, más modelos, widget nuevo y dos interruptores de avisos.
- **Diseño propio** (`ui/Inicio.kt`, `ui/Tema.kt`): ya no copia el aspecto de CAPod. Colores propios (verde azulado, como el
  icono) en claro y oscuro. Inicio: arriba el dibujo de tus AirPods con su modelo, «Cerca/Conectados/Vistos hace…» y la señal;
  debajo una tarjeta con tres aros de batería (izquierdo, derecho y caja; uno solo en cascos) dibujados con Canvas, el dibujo
  dentro, el % debajo, una línea corta («Puesto · micro · 3h 10m», «En la caja», «Cargando · 8m», «Abierta») y un círculo
  verde con rayo si carga; aro verde, rojo por debajo del 20 % (el umbral del aviso de batería baja), como el widget del iPhone. Las cargas que quedan en la caja, debajo.
  «Dónde está la caja» sigue igual (ya no enseña «±0 m» cuando no se sabe la precisión).
- **Dibujos propios** (`res/drawable/dib_*.xml`, nuevos; `Dibujos.kt`): vectores simples hechos para la app, uno por familia:
  AirPods 1.ª/2.ª gen., 3.ª gen., 4.ª/5.ª gen., Pro (1, 2 y 3), Beats con caja y cascos (AirPods Max y Beats de diadema).
  Izquierdo, derecho (el izquierdo en espejo) y caja. **Borrados** los PNG de CAPod (`res/drawable-*/capod_airpods_*.png`).
- **Más modelos** (`Apple.kt`): tabla `Apple.MODELOS` con los códigos de modelo que conoce CAPod (AirPods 1–5, 4 ANC, Pro 1–3,
  Max/Max USB-C/Max 2, Powerbeats Pro 1–2, Beats Fit Pro, Studio Buds/+, Solo Buds, Beats Solo 3/Pro/4, Studio Pro, 360, Flex,
  BeatsX, Powerbeats 3/4; Beats Studio 3 no, su anuncio no lleva un código normal), con nombre, familia de dibujo y datos de
  batería. Cascos y Beats de cuello (una sola batería): se leen como CAPod `SingleApplePods` (pila en el nibble bajo del byte 6,
  carga en el bit 0 de las banderas, puestos en el bit 5 del estado) en `Pods.izq`, con `Pods.unico`; avisos, ventanita,
  notificación y «se desconectaron aquí» lo tienen en cuenta. Estimaciones por modelo (`Estimacion`, `modelo` opcional).
  `Escaneo.esAirPods` reconoce también «Beats» en el nombre del Bluetooth.
- **Modelo de «tus» AirPods** (`Estado.modeloBle`/`modeloOrigen`, `Aprender` en `Logica.kt`, `Motor.anuncios`/`elegirModelo`):
  ya no es fijo (0x0F20). (a) Se aprende solo: con unos AirPods conectados al móvil, un anuncio de un modelo conocido con
  señal ≥ -55 y la tapa abierta o un auricular puesto cuenta un voto; 3 votos seguidos del mismo modelo (separados ≥ 3 s,
  sin pasar 2 min) lo fijan; dos modelos distintos a la vez empiezan de cero. (b) Detalles > «Tus AirPods: … · cambiar» abre
  una lista con todos los modelos y «Detectar solos». Sin modelo aún vale cualquiera, con el pegado a una dirección de la
  v1.3 (no mezcla ajenos). Al actualizar desde la v1.3 se conserva AirPods (2.ª gen.) si el último dato era de ese modelo.
  Diagnóstico enseña el modelo, de dónde sale y los votos.
- **Widget «Baterías»** (`Widget.kt`, `res/layout/widget*.xml`, `res/xml/widget_info*.xml`, `res/drawable/w_*.xml`,
  `res/values*/colors.xml`, `res/values/strings.xml`): como el del iPhone, tarjeta redondeada con un aro por auricular y otro
  para la caja (arco con `ring` + nivel; verde, rojo por debajo del 20 %), el dibujo dentro, el % debajo y un rayo si carga; claro/oscuro
  solos. Dos entradas: 4x2 (la misma clase `AirPodsWidget` de antes: el widget ya puesto pasa solo al aspecto nuevo, sin
  volver a ponerlo) y 2x2 (`AirPodsWidgetPequeno`, nuevo: dos ruedas arriba —izquierdo y derecho—, la caja abajo y al lado la hora del dato y el modelo). Los dos se adaptan al tamaño (4x1 en fila, 2x2, 4x2); en
  Android 12+ con `RemoteViews` por tamaños. Se repinta con cada dato nuevo y al cambiar el modelo.
- **Avisos en Detalles** (`ui/Detalles.kt`, `Vigia.kt`, `Estado.notifBateria`): «Notificación con la batería» (encendido por
  defecto). Apagado: la notificación del servicio (que Android exige) pasa a un canal aparte «Servicio en marcha» de
  importancia mínima, sin batería, sin repintarse y que se puede deslizar (Android 14+); fila «Quitar también ese aviso» que
  abre los ajustes de ese canal. El servicio sigue igual: no se pierde nada. «Ventanita al conectar o abrir la caja» (era
  «Ventanita al abrir la caja»; mismo ajuste `ventanita`): apagado, no sale ni la ventanita ni la notificación que la sustituye.
- `LICENSE` y `README.md`: qué sigue viniendo de CAPod (protocolo AAP, filtro y bits BLE, códigos de modelo y datos de batería,
  HiddenApiBypass, estimaciones) y qué ya no (aspecto, colores, dibujos).
- Pruebas nuevas: `V14Test` (18). Total 98, 0 fallos.

## 1.4.1 (versionCode 7, 2026-12-14)
- **Widget en gris oscuro con los AirPods desconectados** del móvil: fondo gris oscuro, ruedas grises, dibujos apagados, sin rayo de
  carga y «Desconectados · hora» donde cabe. Con los AirPods conectados vuelve a su color. Se repinta al conectar y desconectar
  (`Widget.kt` `vistas(…, conectado)`, `Motor.conexion`; `widget_fondo_apagado.xml`, `w_aro_gris.xml`, colores `widget_apagado_*`).
- **«Asistente de voz del móvil» en el doble toque no abría nada**: desde segundo plano la ventanita de Gemini de la app de Google
  se cerraba sola. Ahora abre la app de Gemini (lo que ya funcionaba eligiendo «Gemini»); sin Gemini, el camino de antes (`Botones.kt`).
- **Notificación «AirPods conectados» con el aspecto nuevo**: las mismas ruedas con dibujo y % que el widget (`Widget.notificacion`,
  `Vigia.aviso`, `DecoratedCustomViewStyle`). El texto de siempre queda para la pantalla de bloqueo y la accesibilidad.
