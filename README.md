<div align="center">

  <img src="brand/kazevel_identity_banner.png" alt="Sistema de Identidad Unificado · Kazevel OS &amp; Kazevel Air" width="100%" />

  <br /><br />

  <h1>Kazevel OS &amp; Kazevel Air</h1>
  <p><strong>Cabina deportiva digital para radios Android + enlace inalámbrico de bolsillo</strong></p>

  <p>
    <a href="https://github.com/GregoryDev08/KazevelOS/releases/tag/v10.0">
      <img src="https://img.shields.io/badge/Kazevel_OS-v10.0-FF2A54?style=for-the-badge&labelColor=070B14" alt="Kazevel OS v10.0" />
    </a>
    <a href="https://github.com/GregoryDev08/KazevelOS/releases/tag/air-v1.0.0">
      <img src="https://img.shields.io/badge/Kazevel_Air-v1.0.0-00E5FF?style=for-the-badge&labelColor=060A12" alt="Kazevel Air v1.0.0" />
    </a>
    <img src="https://img.shields.io/badge/APK_Universal-28.99_MB_(-66.9%25)-10B981?style=for-the-badge&labelColor=070B14" alt="APK Universal" />
    <img src="https://img.shields.io/badge/ABI-armeabi--v7a_%7C_arm64--v8a-64748B?style=for-the-badge&labelColor=070B14" alt="ABIs" />
  </p>

  <p>
    <a href="https://gregorydev08.github.io/KazevelOS/"><strong>🌐 Portal Oficial</strong></a> &nbsp;·&nbsp;
    <a href="https://gregorydev08.github.io/KazevelOS/panel/"><strong>🎛️ Panel OTA</strong></a> &nbsp;·&nbsp;
    <a href="https://github.com/GregoryDev08/KazevelOS/releases/tag/v10.0"><strong>⬇ Descargar OS</strong></a> &nbsp;·&nbsp;
    <a href="https://github.com/GregoryDev08/KazevelOS/releases/tag/air-v1.0.0"><strong>⬇ Descargar Air</strong></a>
  </p>

</div>

---

<p align="center">
  <img src="brand/kazevel_ecosystem_hero.webp" alt="Ecosistema Kazevel OS y Kazevel Air" width="100%" />
</p>

## Historia y filosofía de marca

**Kazevel** nace de la unión entre ***Kaze* (風, viento en japonés)** y ***Vel* (velocidad)**.  
Inspirado en la nitidez de los tableros nocturnos JDM y la aerodinámica contemporánea, el sistema se divide en dos piezas diseñadas como una sola plataforma por **GreSoft Automotive**:

| Componente | Paquete | Color funcional | Rol en el vehículo |
|---|---|---|---|
| <img src="brand/kazevel_os_logo.png" width="38" align="absmiddle" /> &nbsp;**Kazevel OS** | `com.kazevel.os` | ![#FF2A54](https://img.shields.io/badge/Carmesí-%23FF2A54?style=flat-square) | Sistema de inicio, mapas, multiventana, telemetría, voz neural y modo Valet en el radio Android. |
| <img src="brand/kazevel_air_logo.png" width="38" align="absmiddle" /> &nbsp;**Kazevel Air** | `com.kazevel.air` | ![#00E5FF](https://img.shields.io/badge/Cian_Eléctrico-%2300E5FF?style=flat-square) | App móvil compañera (Kotlin/Compose) para control inalámbrico, puente de notificaciones, widgets y alarma BLE opcional. |

> **Identidad unificada:** ambas aplicaciones comparten exactamente la misma geometría **"K"** facetada en titanio cepillado sobre obsidiana (`#070B14`). **Carmesí** identifica la cabina (**OS**) y **cian eléctrico + ondas inalámbricas** identifican el enlace móvil (**Air**).

---

## Arquitectura del ecosistema

```mermaid
flowchart LR
    subgraph PHONE["📱 Kazevel Air (Celular)"]
        AIR_UI["Control · Apps · Ajustes"]
        NOTIF["Notificaciones &amp; Llamadas"]
        WIDGETS["Widgets: Mi Auto &amp; Alarma"]
        BLE["Transmisor BLE 0xFFF0"]
    end

    subgraph RADIO["🚘 Kazevel OS (Radio Android)"]
        SPP["Servidor SPP / JSON"]
        HOME["9 Temas + Modular Glass"]
        MULTI["FreeformHost / Split-Screen"]
        TRIPS["Viajes · Valet · Mantenimiento"]
        VOICE["Voz Neural Offline"]
    end

    subgraph CLOUD["☁️ Nube y OTA"]
        GH["GitHub Releases"]
        ACTIONS["GitHub Actions"]
        SHEETS["Google Sheets / Apps Script"]
        PANEL["Panel Web OTA"]
    end

    AIR_UI <-->|"Bluetooth SPP"| SPP
    NOTIF -->|"Mensajes &amp; Estado"| SPP
    TRIPS -->|"Alertas &amp; Respaldo"| AIR_UI
    BLE -.->|"Opcional (OFF por defecto)"| ALARM["🔐 Módulo Alarma"]
    GH -->|"Automático"| ACTIONS --> SHEETS --> PANEL
    GH -.->|"Fallback directo"| RADIO
    GH -.->|"UpdateChecker"| PHONE
```

---

## Vista real de Kazevel OS en el vehículo

<p align="center">
  <img src="docs/preview.jpg" alt="Kazevel OS en pantalla automotriz" width="100%" />
</p>

---

## Funciones completas de **Kazevel OS** *(Radio Android)*

| Módulo | Qué incluye |
|---|---|
| 🎨 **9 Temas Visuales** | 8 temas clásicos de alta legibilidad + **9.º tema `Modular Adaptive Glass`** adaptable a cualquier pantalla, con **drag & drop**, día/noche automático y selector de color de acento. |
| 🪟 **Multiventana Real** | **`FreeformHost`** en Android 9+ (`API 28+`) para incrustar Waze / Google Maps dentro del dashboard + fallback automático a **Pantalla Dividida nativa** en Android 7/8 (`API 24–27`). |
| 💎 **Barra *Liquid Glass*** | Cápsula centrada con botones cómodos (`Inicio`, `Apps`, `Atrás`), reloj tabular e indicadores dinámicos (`USB 1/2`, `Campana`, `Batería del celular`, `BT`, `Wi-Fi`, `GPS`) ocultos cuando no se usan. |
| ⏱ **Reloj y Herramientas** | Toca cualquier reloj para abrir hora local (`HH:mm:ss`), cronómetro con vueltas y temporizador con presets y alerta sonora. |
| 📲 **Puente *Mi Celular*** | Banner flotante de notificaciones y **llamadas entrantes** (*Contestar / Colgar*), lectura por voz, respuestas rápidas, favoritos, *Buscar celular*, linterna ON/OFF, No Molestar y texto/TTS. |
| 🧭 **Viajes y Modo Valet** | Registro automático de viajes por GPS (`TripHistoryStore`), **Modo Valet** con PIN de 4 dígitos y alertas de velocidad/distancia hacia el celular. |
| 🔧 **Mantenimiento Inteligente** | Recordatorios por kilometraje con aviso por voz en el radio y notificación local en **Kazevel Air**. |
| 🎙 **Voz Neural Offline** | Voces ligeras descargadas automáticamente en segundo plano al haber internet (`VoiceAutoDownloader`), con `TtsClient` corregido. |
| 🔐 **Alarma BT Opcional** | **Desactivada por defecto.** Al activarla aparecen botones vectoriales *Abrir / Cerrar* y menú *Control de Alarma* (*Maletero, Sonar alarma, Modo silencio*). |
| 🚀 **OTA Inteligente** | Sincronización con Google Sheets + fallback automático a **GitHub Releases API** y aviso flotante en pantalla. |

---

## Funciones completas de **Kazevel Air** *(App Móvil)*

| Módulo | Qué incluye |
|---|---|
| 🎛 **Control SPP en Vivo** | Dial giratorio táctil de volumen MCU, *mute*, reproducción, cambio rápido de fuente (`BT / Local / Radio / App`), sintonizador FM/AM y lanzador de apps del radio. |
| 🔔 **Notificaciones y Llamadas** | Reenvío selectivo (lista blanca de apps + modo privacidad), respuestas rápidas con `RemoteInput`, batería/red/reloj y puente `CallStateBridgeReceiver`. |
| 📍 **Estacionamiento Automático** | Guarda la ubicación GPS del auto al desconectar Bluetooth, botón *Cómo llegar* y envío de destinos desde Google Maps / Waze / WhatsApp hacia el radio. |
| 💾 **Respaldo y Telemetría** | Sincronización de respaldo del vehículo, **edición remota de odómetro y combustible**, contactos favoritos y utilidades remotas (*Buscar mi celular*, linterna, DND, texto/TTS). |
| 🧩 **Widgets de Inicio** | **`MyCarWidget`** (odómetro, combustible, estacionamiento) y **`AlarmCompactWidget`** (protegido por el interruptor opcional de alarma). |
| 🛡 **Alertas Locales** | Notificaciones en el teléfono para recordatorios de mantenimiento, alertas de **Modo Valet** y resúmenes de viaje (`LocalAlertNotifier`). |
| 🔐 **Alarma BLE Opcional** | Protocolo `0xFFF0` compatible con *Car-Alarm* (trama de comando + reset de 300 ms), código autogenerado editable y botón de *Código de estudio*. **Desactivada por defecto.** |
| 🔄 **Actualizaciones OTA** | Verificador integrado (`RemoteUpdateChecker`) contra GitHub Releases (`air-v*`) con banner flotante. |

---

## Optimización extrema de peso (Arquitectura universal)

| Versión | Peso `KazevelOS.apk` | Arquitectura | Optimización aplicada |
|---|---|---|---|
| Antes (v9.x) | `86.62 MB` | Universal | Voces embebidas + librerías `.so` sin comprimir + PNG/JPG |
| **Actual (v10.0)** | **`28.99 MB` (−66.9%)** | **`armeabi-v7a` + `arm64-v8a`** | `.so` con `deflate-9` (**~−33 MB**), voces descargables (**−21.54 MB**), imágenes WebP (**−1.7 MB**) |

---

## Automatización de Releases y OTA

1. Actualiza `versionCode`/`versionName` (`AndroidManifest.xml` para **Kazevel OS**, `KazevelAir/app/build.gradle.kts` para **Kazevel Air**).
2. Publica un Release en GitHub adjuntando el APK:
   - `v10.x` → **Kazevel OS** (`edicion: TODAS`)
   - `air-v1.x.x` → **Kazevel Air** (`edicion: KAZEVEL_AIR`)
   - Marca **Pre-release** para publicarlo en canal `BETA` (si no, `STABLE`).
3. **GitHub Actions** ([`publish-release.yml`](.github/workflows/publish-release.yml)) envía automáticamente el release a **Google Sheets** (`Code.gs`).
4. También puedes importar releases manualmente desde el [Panel Web OTA](https://gregorydev08.github.io/KazevelOS/panel/) usando el botón **⬇ Sincronizar GitHub**.

---

## Compilación y firma

### Firma oficial (fuera de Git)
- Keystore local: `keys/kazevel.keystore` (`alias: kazevel`, `DN: CN=Kazevel OS, O=GreSoft Automotive, C=EC`).
- Sobreescribible por variables de entorno: `KEYSTORE`, `KEYSTORE_PASS`, `KEY_ALIAS`.

### Kazevel OS (sin Gradle)
```bash
sh build.sh
# Salida: build/KazevelOS.apk (universal armeabi-v7a + arm64-v8a)
```

### Kazevel Air (Gradle)
```bash
cd KazevelAir
./gradlew :app:testDebugUnitTest :app:assembleDebug
# Salida: KazevelAir/app/build/outputs/apk/debug/app-debug.apk
```

---

## Estructura del repositorio

```text
KazevelOS/
├── .github/workflows/        # CI (Kazevel OS, Kazevel Air) y webhook OTA hacia Sheets
├── brand/                    # Logos maestros (OS/Air), banner de identidad y hero render
├── docs/                     # Portal web GitHub Pages + assets + Panel OTA (/panel/)
├── assets/                   # Fondos y sprites optimizados (.webp)
├── res/                      # Mipmaps unificados, drawables vectoriales y recursos
├── src/com/kazevel/os/       # Código fuente de Kazevel OS (Java)
├── KazevelAir/               # App móvil compañera com.kazevel.air (Kotlin / Compose)
├── tools/sheets/Code.gs      # Backend API de Google Apps Script
└── build.sh                  # Script de compilación y firma universal
```

---

<p align="center">
  <img src="brand/kazevel_os_logo.png" width="28" align="absmiddle" />
  &nbsp;
  <strong>Kazevel OS &amp; Kazevel Air</strong> · Desarrollado por <strong>GreSoft Automotive</strong> · Latacunga, Ecuador
  &nbsp;
  <img src="brand/kazevel_air_logo.png" width="28" align="absmiddle" />
</p>
