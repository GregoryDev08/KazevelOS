# Kazevel OS

Launcher automotriz Android desarrollado por **GreSoft Automotive** para radios widescreen (`1024×600`, `1280×720`, `1920×1080`, `2000×1200`), tablets y celulares montados en el vehículo.

## Novedades principales (v12.0)

### 17 temas independientes (Modo Oscuro y Modo Claro reales)
Sin sub-variantes ocultas, sin flores de cerezo ni acentos rosados. Todos los temas incorporan barra superior flotante **Liquid Glass** única (sin relojes duplicados en tarjetas laterales), dock inferior unificado con botón **`ABRIR / CERRAR` estrictamente opcional** y mapa nativo en vivo en cada tarjeta:

1. **Kazevel OS** — Tablero insignia con fondo limpio, tarjetas y velocímetro nativos.
2. **Luxury OEM Minimalist** — Estética de salón automotriz con dock y estado.
3. **Split Drive 70/30** — Mapa dominante con columna de telemetría, audio y video.
4. **Cyber Motorsport HUD** — Cabina de competición con barra LED y acceso **Racing**.
5. **Bento AMOLED Pure Black** — Negro puro real en oscuro y contraste cerámico en claro.
6. **Overland Tactical 4x4** — Brújula, altitud, odometría y acabados tácticos mate.
7. **JDM Midnight Street** — Montaña nocturna/diurna, carbono, acentos rojos y acceso **Racing**.
8. **Bento Map** — Reproductor reactivo, mapa nativo (`Mapa/Waze | Video | OBD-II`) y estado.
9. **Tesla Road** — Carril infinito en perspectiva con vista trasera y acceso **Racing**.
10. **Clean Light** — Paisaje diurno/nocturno con tarjetas cerámicas limpias y modo video.
11. **Car Audio** — Arco segmentado, analizador real, consola de potencia y acceso **Racing**.
12. **Sound Stage Pro** — Rack DSP en aluminio anodizado con acceso **Racing**.
13. **Open Show** — Escenario exterior cian/cobalto con control AMP y acceso **Racing**.
14. **SPL Carbon** — Fibra de carbono 3K real, metal mecanizado, velocímetro en cono subwoofer, perilla táctil y salida remota.
15. **Highway Motion — EV Dark** — Autopista eléctrica infinita en perspectiva con vista trasera, frenos reactivos y acceso **Racing**.
16. **Highway Motion — Synthwave 80s** — Horizonte retro-futurista en ámbar, índigo y cian con vista trasera y acceso **Racing**.
17. **Highway Motion — Day Pearl** — Autopista diurna luminosa con paneles perla y minimapa nativo.

### Mapa Nativo Táctico y sincronización con Waze / Google Maps
- Geocodificación real (**Photon** → **Nominatim**) y geocodificación inversa para el modal satinado `"Este punto"`.
- Ruteo vehicular real (**FOSSGIS OSRM** → **OSRM Demo** → **Valhalla**) con rutas alternativas, polilínea con flechas direccionales, guía por carriles, ETA, recálculo y zonas offline reales.
- Fallback seguro de ubicación de origen cuando el GPS aún no fija señal en frío.
- **Sincronización externa (`ExternalNavSyncService`):**
  - **Capa 1 (`NotificationListenerService`):** escucha notificaciones activas de `com.waze` y `com.google.android.apps.maps` (desactivable y omitido en edición `safe`).
  - **Capa 2 (`AccessibilityService`, opcional con consentimiento explícito):** lectura de destino en pantalla de Waze cuando la notificación no lo incluye completo.
  - **Capa 3 (Intents `geo:`, `ACTION_SEND` y Kazevel Air):** acepta enlaces `waze.com`, `maps.app.goo.gl` y destinos enviados desde el teléfono.

### Perfiles por vehículo, Carretera Infinita y Modo Racing
- **Perfil calibrable (`VehicleProfile`):** escala máxima del velocímetro (`160–320`), unidad (`km/h` / `mph`), RPM máximo y *redline*, fuente (`AUTO` / `GPS` / `OBD-II`) y calibración (`±%` / `±km/h`).
- **Motor `HighwayRoadView` de 4 capas:** horizonte WebP, asfalto *seamless* proyectado en perspectiva (`drawBitmapMesh`), postes en perspectiva `1/z` y vista trasera con luces de freno reactivas al desacelerar. Se detiene completamente en `0 km/h`.
- **Modo Racing (`DragTimerDialog` + `DragPhysicsEngine`):** `0–100 km/h`, `0–60 mph`, `1/4 de milla (402.3 m)`, `1/8 de milla`, `0–200 m`, `100–200 km/h`, `Crono libre`, árbol de salida opcional, gráfica velocidad vs. tiempo, fuerza G e historial persistente por vehículo (Última, PB, Promedio, Top Speed, delta).

### "Mi Celular" personalizable y Modo Video automático
- **Ventanas flotantes satinadas (`SakuraDialog`):** estilo limpio oscuro y claro sin flores de cerezo ni acentos rosados.
- **`Mi Celular` (`PhoneHubDialog`):** marco realista de smartphone, catálogo de **26 controles** (`PhoneControlsCatalog`), editor `Personalizar controles` (activar/desactivar, reordenar `↑/↓`, cuadrícula paginada `2×3` o `2×4`), Favoritos y `Viajes / Valet` siempre visibles juntos.
- **Modo Video universal (`VideoScanner` + `InlineVideoView`):** escaneo asíncrono en segundo plano a través de `MediaStore` y recorrido profundo de memoria interna y **todas** las memorias USB externas, sin exigir carpetas fijas, separando `Memoria Interna` y `Memoria USB`.

## Compilación y pruebas

```bash
# Compilar ambas ediciones firmadas (Full y Safe)
EDITION=both sh build.sh

# Ejecutar pruebas puras JVM (OBD, geocodificación/ruteo real, velocímetro, drag, Waze, controles, video)
mkdir -p build/test_classes
javac --release 8 -encoding UTF-8 -d build/test_classes \
  src/com/kazevel/os/{ObdProtocol,NavApiClient,VehicleProfile,DragPhysicsEngine,WazeNavParser,PhoneControlsCatalog,VideoScanner}.java \
  tests/com/kazevel/os/*.java
java -cp build/test_classes com.kazevel.os.NavRoutingIntegrationTest
```

### Permisos opcionales en el radio Android
- **Acceso a notificaciones:** necesario para sincronizar música, notificaciones del celular y rutas activas desde Waze / Google Maps.
- **Accesibilidad (opcional, solo edición Full):** permite Atrás/Recientes y lectura opcional de destino dentro de Waze.
- **Almacenamiento / Video (`READ_MEDIA_VIDEO`):** necesario para detectar videos en memoria interna y USB.
- **Ubicación precisa:** necesaria para velocímetro GPS, navegación y Modo Racing.
