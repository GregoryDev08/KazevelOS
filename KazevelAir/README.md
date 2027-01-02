# Kazevel Air

Aplicación compañera Android (Kotlin + Jetpack Compose) para enlazar tu teléfono con **Kazevel OS** por Bluetooth SPP.

## Capacidades principales (v2.1.0)
- **Estado real en vivo (`PhoneStateMonitor`):** batería, estado de carga, red, operador, hora, linterna real (`CameraManager.TorchCallback`), No Molestar, timbre, volumen multimedia, Wi-Fi, modo avión, Bluetooth, NFC, ubicación, sincronización, ahorro de batería, rotación automática, brillo y modo oscuro.
- **Compatibilidad Android 10–15+ y Google Play (`PhoneUtilitiesHelper`):**
  - **Ejecución directa** donde Android lo permite con permisos estándar: linterna, No Molestar, timbre, volumen multimedia, buscar celular (con aviso de silenciado), brillo y rotación (con `WRITE_SETTINGS`), cámara rápida y envío de ubicación.
  - **Ajustes restringidos** (Wi-Fi, Datos móviles, Hotspot, Modo avión, Bluetooth, NFC, Ubicación, Ahorro de batería, Modo oscuro, Sincronización): abren el **Panel oficial (`Settings.Panel.*`)** o la **pantalla de ajustes exacta del SO** sin usar hacks ni provocar `SecurityException`. Incluye un hook `SecureSettingsAdapter` desactivado por defecto para configuraciones avanzadas manuales vía ADB.
- **Notificaciones y llamadas:** puente bidireccional con respuestas rápidas, lectura por voz y controles de llamada (en sabor `full`; omitido en sabor `safe`).
- **Compañero vehicular:** estacionamiento, alertas de mantenimiento, modo valet, historial de viajes y combustible.

## Compilación y pruebas

```bash
./gradlew :app:testFullDebugUnitTest :app:assembleFullDebug :app:assembleSafeDebug --no-daemon
```
