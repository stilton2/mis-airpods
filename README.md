# Mis AirPods

Android app (Kotlin, Jetpack Compose) that shows the battery of your AirPods (case, left, right) and remembers
**where the case was left**. Android has no "Find My" for AirPods. Like CAPod, this app reads the AirPods in two ways:
while they are connected to the phone, over Apple's AAP protocol on classic Bluetooth (L2CAP PSM 0x1001: exact battery,
charging, in ear / in case, microphone); and from the Bluetooth LE advertisements ("proximity pairing", manufacturer
0x004C, type 0x07: battery in tens, lid). It combines that with location and activity recognition.

- Battery of case / left / right, charging, in or out of the case, lid open. Last value with its time ("hace 2 h") when the case is closed.
- Saves a place when you take a pod out, put them back, or they disconnect; "aquí aparcaste" when you get out of a vehicle.
- Notice "La caja de los AirPods se ha quedado en el coche"; low-battery notices (< 20 %, once per drop).
- Map of the last week (OpenStreetMap through osmdroid, no API key) and a "Cómo llegar" button that opens Google Maps.
- Popup with the battery when you open the lid next to the phone, and a home-screen widget.
- "Diagnóstico" screen: raw and decoded advertisements, to check the decoding with your own AirPods.
- v1.2: read and change the double-tap action per pod (AAP control 0x0C), double tap with nothing playing opens a voice
  assistant (own media session + AAP 0x39 claim), rename (AAP 0x1A), battery history chart with wear trend, "te dejas la
  caja" anywhere, speak the caller's name through the pod, time worn per day, and a microphone test.
- v1.4: own design and drawings; works with any AirPods or Beats model CAPod knows (AirPods 1-5, Pro 1-3, Max, Powerbeats,
  Beats Fit Pro, Studio/Solo Buds, Beats headphones). The app learns which model yours are (strong advertisement with the
  lid open or a pod in the ear while they are connected, 3 times in a row) or you pick it in "Detalles". Until it knows,
  it does not mix your AirPods with other people's (it sticks to one Bluetooth address). Home-screen widget "Baterías"
  like the iPhone one (rings for left, right and case), 2x2 and 4x2. Switches for the battery notification and the popup.

The interface is in Spanish. Tested with AirPods 2 on a Samsung S24 (minSdk 30); other models are decoded as in CAPod but
have not been tested with real devices. On Samsung phones with One UI 8 (Android 16) the direct AAP connection does not
work (missing Google Bluetooth fix, arrives with One UI 9 / Android 17), so double-tap settings and rename are not
available there; battery and in-ear come from BLE.

### Notification while connected
Android requires a foreground service to show a notification. With "Notificación con la batería" on (default) it shows
the battery. Off, it moves to a separate minimum-importance channel ("Servicio en marcha": no status-bar icon, no
battery, can be swiped away on Android 14+); you can turn that channel off in the system settings and the app keeps
working the same.

## Instalar (en español)
1. En el móvil, abre **Releases** (a la derecha en esta página) y descarga el último `mis-airpods-X.Y.Z.apk`.
2. Ábrelo. Android pedirá permiso para «instalar apps desconocidas» desde el navegador o Archivos: actívalo para esa app.
3. Instala y abre **Mis AirPods**. Ve aceptando los permisos que pide (Bluetooth, ubicación, actividad física, notificaciones).
4. Conecta los AirPods al móvil y abre la caja cerca: en Inicio sale la batería.
Para actualizar, descarga el APK nuevo e instálalo encima (no se pierden los datos).

## Privacy
Everything stays on the phone. The only network use is downloading OpenStreetMap map tiles for the map screen.
Places are deleted after 7 days; battery readings and time worn after 60 days. No analytics, no accounts.
The caller announcement reads the contacts and the incoming number only while ringing and stores nothing.

## Build
```
JAVA_HOME=<JDK 21> ./gradlew assembleDebug
```
Release signing is optional: put a `firma.properties` (storeFile, storePassword, keyAlias, keyPassword) in the project root.
The app uses a hidden Android API (`createInsecureL2capSocket`) through a reflection trick, like CAPod.

## Credits and licences
**Licence: GPL-3.0** (see `LICENSE` and `COPYING`). Since v1.1 based on CAPod (https://github.com/d4rken-org/capod, GPL-3.0).
From CAPod: the AAP reading over classic Bluetooth (L2CAP PSM 0x1001), the BLE scan filter/settings and bit meanings,
the model codes and per-model battery data, the hidden-API helper (itself based on LSPosed/AndroidHiddenApiBypass,
Apache 2.0) and the battery estimates.
Not from CAPod since v1.4: design, colours and drawings are this app's own (`res/drawable/dib_*.xml`).
Small line icons: Material Icons (Google, Apache 2.0).
Libraries: Jetpack Compose / Material 3, Play Services Location (Google), osmdroid (Apache 2.0).
Not affiliated with Apple or CAPod. "AirPods" is a trademark of Apple Inc.
