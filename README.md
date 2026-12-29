# GreSoft Automotive · Launcher & Remote

Sistema automotriz integrado para radios Android y teléfonos compañeros, compuesto por dos aplicaciones conectadas mediante **Bluetooth SPP (JSON bidireccional)** y **BLE Advertising**:

- **GreSoft Launcher** (raíz del repositorio): pantalla de inicio para radios Android (9 temas visuales incluyendo *Modular Adaptive Glass*), barra *Liquid Glass*, herramientas de reloj, voz neural offline descargable bajo demanda, mapa offline/online, historial de viajes, modo Valet, puente de notificaciones/llamadas, y motor multiventana (`FreeformHost` + *Split-Screen*).
- **GreSoft Remote** ([`GreSoftRemote/`](GreSoftRemote/)): app móvil compañera para controlar volumen, fuentes y apps del radio, recibir ubicación de estacionamiento y alertas de mantenimiento, reenviar notificaciones y batería por SPP, responder rápidamente, encontrar el celular, editar odómetro/combustible remotamente, widgets de pantalla de inicio y control opcional de alarma Bluetooth BLE.

---

## Características principales

### GreSoft Launcher (Radio)
- **9 temas visuales** (8 clásicos `PctLayout` + **9.º tema `Modular Adaptive Glass`** adaptable a cualquier pantalla, con **drag & drop**, día/noche automático y color de acento personalizable).
- **Motor multiventana (`FreeformHost` + `TaskMarkActivity`)**:
  - Android 9+ (`API 28+`) con soporte freeform: abre apps como **Waze / Google Maps** dentro del hueco del mapa.
  - Android 7/8 (`API 24–27`): fallback seguro a **Pantalla Dividida nativa** (`NavAccessibilityService`) o apertura directa sin ocultar el inicio.
- **Barra *Liquid Glass* integrada**: cápsula centrada con navegación cómoda (`Inicio`, `Apps`, `Atrás`), reloj tabular, indicadores dinámicos (`USB 1/2`, `Campana`, `Batería del celular`, `Bluetooth`, `Wi-Fi`, `GPS`) y cero sobreposición en temas dinámicos.
- **Reloj y Herramientas (`ClockToolsDialog`)**: hora local (`HH:mm:ss`), cronómetro en segundo plano con vueltas y temporizador con presets y alerta sonora.
- **Puente Celular ↔ Radio**:
  - Banner flotante y centro **"Mi Celular"** (`PhoneHubDialog`) con lectura por voz, respuestas rápidas y descartar.
  - Banner de **llamadas entrantes** (*Contestar / Colgar*) y contactos favoritos.
  - Utilidades remotas: *Buscar celular*, linterna ON/OFF, No Molestar, portapapeles/TTS y sincronización de respaldo.
- **Viajes, Modo Valet y Mantenimiento**:
  - Registro automático de viajes (`TripHistoryStore`) por GPS.
  - **Modo Valet** con PIN de 4 dígitos y alertas de velocidad/distancia.
  - Recordatorios inteligentes de mantenimiento por voz y notificación al celular.
- **Alarma Bluetooth opcional (desactivada por defecto)**: los botones vectoriales **Abrir / Cerrar** y el menú `Control de Alarma` (*Maletero, Sonar alarma, Modo silencio*) solo aparecen si el usuario activa la opción en Ajustes.
- **Actualizaciones remotas (OTA)** con Google Sheets + fallback automático a **GitHub Releases API** y aviso flotante.

### GreSoft Remote (Celular)
- Control remoto SPP de volumen, fuentes, reproducción, sintonizador FM/AM y apps del radio.
- **Alarma vehicular BLE opcional** (protocolo `0xFFF0` idéntico a `Car-Alarm`, trama de comando + trama reset de 300 ms, código autogenerado editable y botón de *Código de estudio*).
- **Puente Celular → Radio**: notificaciones con lista blanca y modo privacidad, respuestas rápidas (`RemoteInput`), batería/red/reloj, *Buscar mi celular* (timbre + vibración + linterna), estacionamiento automático al desconectar BT y *Compartir ubicación* desde Google Maps/WhatsApp hacia el radio.
- **Widgets de pantalla de inicio** (`AlarmCompactWidget` gated a la alarma opcional + `MyCarWidget` con odómetro, combustible y estacionamiento), alertas locales (`LocalAlertNotifier`), puente de estado de llamadas (`CallStateBridgeReceiver`), editor remoto de odómetro/combustible, respaldo/restauración, favoritos y verificador OTA (`RemoteUpdateChecker`).

---

## Optimización de peso del APK (Arquitectura universal)
- Resultado: **`GreSoftLauncher.apk` baja de 86.62 MB a 28.65 MB (−66.9%)** manteniendo arquitectura universal (`armeabi-v7a` + `arm64-v8a`).
- **Compresión `deflate-9`** de las librerías nativas `.so` (con `android:extractNativeLibs="true"`): ahorro de **~33 MB**.
- **Sin voces integradas dentro del APK ni del repositorio** (`-21.54 MB` en APK / `~44 MB` en Git): las voces neurales se descargan automáticamente en segundo plano al detectar conexión a internet (`VoiceAutoDownloader`), con corrección del contador de fallos en `TtsClient`.
- **Imágenes y sprites convertidos a WebP**: ahorro adicional de **~1.7 MB** conservando transparencia.

---

## Compilación

### GreSoft Launcher (sin Gradle)
```bash
sh build.sh
```
Genera `build/GreSoftLauncher.apk` (arquitectura universal `armeabi-v7a` + `arm64-v8a`).

### GreSoft Remote (Gradle)
```bash
cd GreSoftRemote
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
Genera `GreSoftRemote/app/build/outputs/apk/debug/app-debug.apk`.

---

## Estructura del repositorio
```
.
├── .github/workflows/       # CI para Launcher y Remote
├── assets/                  # Fondos y sprites optimizados (.webp)
├── res/                     # Drawables vectoriales y recursos
├── src/com/gresoft/         # Código fuente de GreSoft Launcher
├── GreSoftRemote/           # App móvil compañera (Kotlin / Compose)
├── build.sh                 # Script de compilación universal
└── README.md
```
