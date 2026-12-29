<div align="center">
  <img src="brand/kazevel_os_logo.png" alt="Kazevel OS" width="112" />
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="brand/kazevel_air_logo.png" alt="Kazevel Air" width="112" />
  <h1>Kazevel OS &amp; Kazevel Air</h1>
  <p><strong>Cabina deportiva digital + enlace inalámbrico de bolsillo</strong><br/>Desarrollado por <strong>GreSoft Automotive</strong></p>
</div>

---

## Historia y filosofía de marca

**Kazevel** nace de la fusión entre ***Kaze* (風, viento en japonés)** y ***Vel* (velocidad)**.  
Inspirado en la precisión de los tableros nocturnos JDM y la aerodinámica contemporánea, el ecosistema está dividido en dos piezas diseñadas para trabajar como un solo cuerpo:

- **Kazevel OS** (`com.kazevel.os`, raíz del repositorio): sistema de inicio y telemetría para radios Android. Estética oscura con acentos titanio y carmesí (`#FF2A54`), 9 temas visuales, multitarea real, voz neural descargable y control total de cabina.
- **Kazevel Air** (`com.kazevel.air`, [`KazevelAir/`](KazevelAir/)): aplicación móvil compañera con acentos hielo y cian eléctrico (`#00E5FF`). Enlaza el celular al radio por Bluetooth SPP, proyecta notificaciones/llamadas, resguarda respaldos, ubica tu estacionamiento y habilita control BLE opcional de alarma.

---

## Características principales

### Kazevel OS (Radio Android)
- **9 temas visuales** (8 clásicos `PctLayout` + **9.º tema `Modular Adaptive Glass`** adaptable a cualquier pantalla, con **drag & drop**, cambio automático día/noche y selector de color de acento).
- **Motor multiventana (`FreeformHost` + `TaskMarkActivity`)**:
  - Android 9+ (`API 28+`) con soporte freeform: abre apps como **Waze / Google Maps** dentro del área del mapa.
  - Android 7/8 (`API 24–27`): fallback seguro a **Pantalla Dividida nativa** (`NavAccessibilityService`) o apertura directa sin ocultar el inicio.
- **Barra *Liquid Glass* integrada**: cápsula centrada con navegación cómoda (`Inicio`, `Apps`, `Atrás`), reloj tabular, indicadores dinámicos (`USB 1/2`, `Campana`, `Batería del celular`, `Bluetooth`, `Wi-Fi`, `GPS`) y cero sobreposición en temas dinámicos.
- **Reloj y Herramientas (`ClockToolsDialog`)**: hora local (`HH:mm:ss`), cronómetro en segundo plano con vueltas y temporizador con alerta sonora.
- **Puente Celular ↔ Radio**:
  - Banner flotante y centro **"Mi Celular"** (`PhoneHubDialog`) con lectura por voz, respuestas rápidas y descartar.
  - Banner de **llamadas entrantes** (*Contestar / Colgar*) y contactos favoritos.
  - Utilidades remotas: *Buscar celular*, linterna ON/OFF, No Molestar, texto/TTS y sincronización de respaldo.
- **Viajes, Modo Valet y Mantenimiento**:
  - Registro automático de viajes (`TripHistoryStore`) por GPS.
  - **Modo Valet** con PIN de 4 dígitos y alertas de velocidad/distancia.
  - Recordatorios inteligentes de mantenimiento por voz y notificación en el celular.
- **Alarma Bluetooth opcional (desactivada por defecto)**: los botones vectoriales **Abrir / Cerrar** y el menú *Control de Alarma* (*Maletero, Sonar alarma, Modo silencio*) solo aparecen cuando el usuario activa la opción en Ajustes.
- **Actualizaciones remotas (OTA)** con Google Sheets + fallback automático a **GitHub Releases API** y aviso flotante.

### Kazevel Air (Celular)
- Control inalámbrico SPP de volumen, fuentes, reproducción, sintonizador FM/AM y apps del radio.
- **Alarma vehicular BLE opcional** (protocolo `0xFFF0` idéntico a `Car-Alarm`, trama de comando + trama reset de 300 ms, código autogenerado editable y botón de *Código de estudio*).
- **Puente Celular → Radio**: notificaciones con lista blanca y modo privacidad, respuestas rápidas (`RemoteInput`), batería/red/reloj, *Buscar mi celular* (timbre + vibración + linterna), estacionamiento automático al desconectar BT y *Compartir ubicación* desde Google Maps/WhatsApp hacia el radio.
- **Widgets de pantalla de inicio** (`AlarmCompactWidget` protegido por la alarma opcional + `MyCarWidget` con odómetro, combustible y estacionamiento).
- **Alertas y utilidades**: notificaciones locales (`LocalAlertNotifier`), puente de estado de llamadas (`CallStateBridgeReceiver`), editor remoto de odómetro/combustible, respaldo/restauración, favoritos y verificador OTA (`RemoteUpdateChecker`).

---

## Optimización de peso (Arquitectura universal)
- **`KazevelOS.apk`: 28.65 MB** (bajó desde 86.62 MB, **−66.9%**) manteniendo arquitectura universal (`armeabi-v7a` + `arm64-v8a`).
- **Compresión `deflate-9`** en librerías nativas `.so` (ahorro de ~33 MB).
- **Sin voces integradas en el APK ni en el repositorio**: descarga automática en segundo plano al haber internet (`VoiceAutoDownloader`).
- **Imágenes y sprites en WebP** manteniendo transparencia.

---

## Firma y compilación

### Firma
- Keystore oficial local (fuera de Git): `keys/kazevel.keystore` (`alias: kazevel`, `CN=Kazevel OS, O=GreSoft Automotive, C=EC`).
- Sobreescribible por variables de entorno: `KEYSTORE`, `KEYSTORE_PASS`, `KEY_ALIAS`.

### Kazevel OS (sin Gradle)
```bash
sh build.sh
```
Genera `build/KazevelOS.apk` (arquitectura universal `armeabi-v7a` + `arm64-v8a`).

### Kazevel Air (Gradle)
```bash
cd KazevelAir
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
Genera `KazevelAir/app/build/outputs/apk/debug/app-debug.apk`.

---

## Estructura del repositorio
```
.
├── .github/workflows/       # CI para Kazevel OS y Kazevel Air
├── brand/                   # Logos maestros en PNG (512x512)
├── assets/                  # Fondos y sprites optimizados (.webp)
├── res/                     # Mipmaps, drawables vectoriales y recursos
├── src/com/kazevel/os/      # Código fuente de Kazevel OS
├── KazevelAir/              # App móvil compañera (com.kazevel.air, Kotlin/Compose)
├── build.sh                 # Script de compilación universal
└── README.md
```

---

<p align="center">Repositorio oficial: <code>github.com/GregoryDev08/KazevelOS</code> · Desarrollado por <strong>GreSoft Automotive</strong></p>
