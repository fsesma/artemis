# PULSAR

Cliente Android de streaming de juegos para Apollo, enfocado en baja latencia, estabilidad y diagnóstico.
Fork independiente de [Artemis](https://github.com/ClassicOldSong/moonlight-android) (a su vez fork de
[Moonlight Android](https://github.com/moonlight-stream/moonlight-android)). Licencia GPLv3, heredada.

- Base: Artemis `404d70db` (14‑sep‑2025).
- Dispositivo de referencia: Samsung Galaxy S24 Ultra (Snapdragon 8 Gen 3) · Apollo en Windows por Ethernet · 2560×1440 @ 120 FPS.

## 1. Decisiones de alcance (aprobadas 2026‑12‑12)

| # | Decisión |
|---|---|
| 1 | Base = PULSAR actual + ports puntuales y atribuidos desde Super Artemis, Perigee y Moonlight upstream. No se fusiona ningún fork entero. |
| 2 | No se incorpora el modo 3D SBS de Artemis HEAD (LiteRT + OpenCV). |
| 3 | `minSdk 26` (Android 8.0). Desaparece el build *root* (solo existía para API ≤ 25). |
| 4 | Solo teléfonos: sin Android TV ni modo de pantalla externa. |
| 5 | El editor de teclado virtual se conserva, reimplementado. |
| 6 | Toda la interfaz en español; el español vive en `res/values/` como idioma por defecto. |
| 7 | LavArtemis descartado (el repositorio no existe). |

## 2. Identidad

| Elemento | Valor |
|---|---|
| applicationId | `com.pulsar.streaming` (debug: `com.pulsar.streaming.debug`) |
| Nombre visible | PULSAR (debug: PULSAR Debug) |
| Paquete Java | `com.limelight` **sin cambios**: los símbolos JNI (`Java_com_limelight_nvstream_jni_MoonBridge_*`) dependen de él. |
| Versión | 0.1.0 (versionCode 1) |

Al cambiar el applicationId, PULSAR genera su propia identidad de cliente: hay que emparejarlo de nuevo con Apollo
y concederle permisos. Puede convivir instalado junto a Artemis.

## 3. Arquitectura

```
UI            PcView · AppView · Game · StreamSettings · PreferenceConfiguration
Sesión        NvConnection ─ NvHTTP / PairingManager (HTTPS, OkHttp, BouncyCastle) · mDNS · WoL
JNI           MoonBridge.java ⇄ jni/moonlight-core/callbacks.c, simplejni.c
Protocolo C   moonlight-common-c (submódulo): RTSP, control ENet, RTP vídeo/audio, FEC, AES‑GCM
Android I/O   binding/video (MediaCodec) · binding/audio (AudioTrack) · binding/input
```

Destino (se añade sin crear módulos Gradle nuevos):

| Paquete | Contenido |
|---|---|
| `binding/video` | Renderer saneado (sin el drenado *latest‑only* ni pacing forzado) |
| `pulsar/telemetry` | Colector con contadores atómicos + histogramas de cubos fijos; snapshot 1 Hz |
| `pulsar/report` | Informe de sesión (JSON con Gson, ya incluida) |
| `pulsar/profile` | Perfiles Estable / Equilibrado / Baja latencia / Personalizado → `PreferenceConfiguration` |

Núcleo nativo: fork propio de `moonlight-common-c` = upstream + los 2 commits de Apollo de ClassicOldSong
(`84af637` comandos de servidor por el canal de control, `c999436` envío de payload vacío).

## 4. Estrategia de integración

- Un port = un commit, con trailers:
  ```
  Ported-from: Arora-Sir/Super-Artemis@f2e8ebff
  Co-authored-by: Nombre <correo>
  ```
- Todos los orígenes son GPLv3. Si alguna vez se toma algo de FSR (MIT), se añade su aviso.
- Ninguna optimización se da por buena sin medición antes/después (ver §7).

## 5. Defectos heredados conocidos (verificados en la base)

| # | Defecto | Ubicación |
|---|---|---|
| 1 | ~~`framePacing` forzado a BALANCED: se ignora el ajuste del usuario~~ **Resuelto en la Fase 6** | `Game.java` (bloque "latency profile selection") |
| 2 | ~~Drenado *latest‑only* activo por defecto: compite con el Choreographer; pérdida autosostenida de frames tras un hipo~~ **Resuelto en la Fase 6 (medido)** | `MediaCodecDecoderRenderer.java` (`LATEST_ONLY_LOW_LATENCY`) |
| 3 | ~~Watchdog C2 fuera del bucle: nunca actúa; `flush()` inútil al cerrar~~ **Eliminado en la Fase 6** | `MediaCodecDecoderRenderer.java` (`WATCHDOG_C2_SLEEP`) |
| 4 | ~~`enqueueNsByPtsUs` usado desde dos hilos sin sincronización; claves en ms~~ **Resuelto en la Fase 5** | `MediaCodecDecoderRenderer.java` |
| 5 | ~~Lectura por reflexión de `forceTightThresholds`, que nadie usa~~ **Eliminado en la Fase 6** | `Game.java` |
| 6 | ~~Bucle de configuración del decoder sin límite (bloques NVIDIA/MTK)~~ **Resuelto en la Fase 6** (sin medir: el S24 usa Qualcomm) | `MediaCodecHelper.setDecoderLowLatencyOptions` |
| 7 | ~~Frecuencia de pantalla leída una sola vez~~ **Resuelto en la Fase 6** (se relee cada segundo; sin medir) | `MediaCodecDecoderRenderer.startRendererThread` |
| 8 | ~~Overlay: "pérdida de paquetes" muestra pérdida de frames; tiempos en ms enteros; formateo en el hilo de decodificación~~ **Resuelto en la Fase 5** | `MediaCodecDecoderRenderer.submitDecodeUnit` |

## 6. Ports planificados

| Prioridad | Cambio | Origen |
|---|---|---|
| ~~P0~~ | ~~Corregir defectos 1, 2, 3, 5, 7~~ Hecho en la Fase 6 (implementación propia, medida) | Super Artemis `f2e8ebff` (parcial) |
| ~~P0~~ | ~~Acotar bucle del decoder (defecto 6)~~ Hecho en la Fase 6 | Super Artemis `f2e8ebff` |
| ~~P0~~ | ~~Medición de decodificación thread‑safe y sub‑ms (defecto 4)~~ Hecho en la Fase 5 con implementación propia | idea: Perigee `DecodeLatencyTracker` |
| P1 | Actualizar moonlight-common-c a upstream + commits Apollo | moonlight-stream/moonlight-common-c |
| P1 | ADPF (`PerformanceHintManager`) | Perigee `AdpfHintSession` |
| P1 | Seguimiento de frecuencia con `DisplayListener` | Perigee `DisplayRateTracker` |
| P1 | Reaplicar `KEY_LOW_LATENCY` tras `start()` | Super Artemis `d5cb32f4` |
| P1 | Overlay fuera del hilo de decodificación (**hecho en la Fase 5**, propio); sin asignaciones por frame en el bucle de render (el `BufferInfo` por vuelta desapareció en la Fase 6) | Perigee `7bd7dd70`, `0a0982d8` |
| P1 | `setProducerThrottlingEnabled(false)` en Android 17+ | Moonlight `6d4c64a5` |
| P1 | Arreglos de trackpad, pantalla completa y Alt derecho (Mac) | Artemis `102ad01b`, `16d21834`, `6a027ce9`, `c888f735`, `278a4020` |
| P2 | MediaCodec asíncrono (con flag), cola Balanced 1 frame, copia JNI única, flags nativos | Perigee / propio — solo con A/B |

Descartados: upscaler FSR/GL, afinidad de CPU, *sustained performance mode*, `InputSender`, ajustes de TVs MediaTek/TCL.

## 7. Plan de pruebas

- Banco fijo (dispositivo de referencia, Apollo de versión fija, HEVC, bitrate fijo, misma escena, batería > 50 %,
  estado térmico inicial "none").
- Métricas internas (Fase 5): decodificación p50/p95/p99, intervalos de presentación, frames descartados/perdidos/repetidos,
  RTT, CPU del proceso, estado térmico, consumo.
- Entrada→pantalla: cámara a 240 fps sobre monitor del host y teléfono, 30 muestras por configuración.
- Perfetto, `dumpsys SurfaceFlinger --latency`, `dumpsys thermalservice`; red degradada con clumsy en el host.
- A/B frente a Artemis en las mismas condiciones; `gradlew test` tras cada cambio.

## 8. Registro de cambios propios

### Fase 3 — Identidad y build
- applicationId `com.pulsar.streaming`, nombre PULSAR, versión 0.1.0; retirados los sufijos `.noir` / `.noirdebug`.
- `minSdk 26`; `APP_PLATFORM android-26` en `jni/Application.mk`.
- Eliminados los product flavors (`root`, `nonRoot_game`) y sus source sets (`app/src/root`, `app/src/nonRoot_game`, `app/src/game`).
  El nombre y la categoría de juego pasan al manifiesto principal.
- NDK `27.0.12077973` → `27.1.12297006` (r27b, mismo major).
- Pendiente para la Fase 4 (hecho, ver abajo): retirar el resto del código evdev y la constante `ROOT_BUILD`.
- Verificación: `assembleDebug` correcto (APK `com.pulsar.streaming.debug`, "PULSAR Debug", minSdk 26).
  Tests unitarios: 46/51; las 5 fallas son preexistentes (idénticas en la base sin cambios, ver §9).

### Fase 4 — Limpieza (listas A y B aprobadas)
Qué se quitó y por qué. Nada de esto toca el protocolo con Apollo, la conexión, la decodificación,
el audio ni los controles.

**Android TV y pantalla externa** (decisión 4: solo móviles)
- Manifiesto: permisos EPG, `leanback`, banner, `LEANBACK_LAUNCHER`/OUYA, `PosterContentProvider`,
  `StartExternalDisplayControlReceiver`, `ExternalDisplayControlActivity`.
- Clases: `TvChannelHelper`, `PosterContentProvider`, `ExternalDisplayControlActivity`,
  `StartExternalDisplayControlReceiver`, `ExternalControllerView`; recursos asociados (banner, iconos).
- `Game`: modo pantalla externa completo (`EXTRA_DISPLAY_ID`, `isOnExternalDisplay()`, escucha de retirada de
  pantalla, `finishSecondScreen()`), rama de refresco para TV, `reportGameLaunched` (canales de TV).
- `UiHelper`: relleno extra de vista para TV. Preferencia `checkbox_enable_fullexdisplay`.

**evdev / build root** (solo existía para el flavor root, API ≤ 25)
- `EvdevCaptureProviderShim`, `jni/evdev_reader/`, argumento `PRODUCT_FLAVOR`, constante `ROOT_BUILD`, regla ProGuard.
- `InputCaptureManager` devuelve siempre `AndroidNativePointerCaptureProvider` (garantizado en API 26+);
  retirados `ShieldCaptureProvider` y `NullCaptureProvider` (ramas inalcanzables).
  `AndroidPointerIconCaptureProvider` se queda: es la clase base. `EvdevListener` se queda: lo usan `Game` y el teclado virtual.

**Idiomas** (v1 solo en español)
- 27 carpetas `values-xx`, `locales_config.xml`, `android:localeConfig`, `LanguagePreference`, `UiHelper.setLocale()`
  y sus 6 llamadas, arrays `language_names/values`, campo `language` de `PreferenceConfiguration`.
- `values-es` se conserva hasta la fusión i18n de esta fase.

**Código para API < 26** (minSdk 26)
- 87 comparaciones `SDK_INT` muertas (77 siempre verdaderas, 10 siempre falsas): ramas desenvueltas o borradas.
  Incluye rutas pre‑Lollipop/Marshmallow de `MediaCodecDecoderRenderer` (`legacyInputBuffers`, respaldo Rec 601,
  parches SPS "antiguos"), `setProcessDefaultNetwork`, vibración sin `VibrationEffect`, refresco por `preferredRefreshRate`.
- 8 anotaciones `@TargetApi`/`@RequiresApi` de nivel ≤ 26; 43 imports sin uso.
- `values-v14`, `values-v21`, `values-v24` fusionadas en `values/`. Verificado con `aapt2 dump`: los estilos
  compilados son idénticos antes y después.

**Lista B**
- Dependencia `MPAndroidChart` (sin uso en el código) y su regla ProGuard. JitPack se mantiene por `ShieldControllerExtensions`.
- `LegacyDatabaseReader{,2,3}`: migraban bases de datos de versiones antiguas de Moonlight; PULSAR es una
  instalación nueva (`com.pulsar.streaming`) y no hay nada que migrar.
- `LuaScripts/`, `appveyor.yml`, `fastlane/`, `store-assets/`: utilidades y metadatos de tiendas de los proyectos de origen.
- ABI: solo `arm64-v8a` y `armeabi-v7a` (filtro `ndkBuild.abiFilters` + splits); borradas las `libopus`/`openssl`
  precompiladas x86/x86_64 y sus pasos en `build-openssl.sh`.
- Ayuda propia en español: [`docs/AYUDA.md`](AYUDA.md) (configuración, solución de problemas, teclas personalizadas).
  `HelpLauncher` y las preferencias apuntan a ella; actualizaciones → releases de PULSAR; enlace de Obtainium a PULSAR.
  Retirados: menú "Fin de servicio de NVIDIA GameStream" (irrelevante con Apollo) y enlace al
  "Performance Dashboard" comunitario de Artemis (sin equivalente en PULSAR).
- Tests heredados rotos, corregidos (eran fallos de los tests, no de la app): los de arranque usan la `Application`
  real de Robolectric; `LayoutInflationTest` infla con `AppTheme` (MaterialComponents); `ProfilesNavigationTest`
  trata `profilesButton` como `View`. Eliminado `StartupCrashTest.testUiHelperCrash` (probaba `setLocale`).

**Español como único idioma (i18n)**
- `res/values/strings.xml` reescrito entero en español con un glosario único: PC, mando, ratón, panel táctil,
  transmisión, tasa de bits, fotogramas, vídeo; mayúscula solo inicial; trato de "tú". Se mantienen los términos
  técnicos (H.264, HEVC, AV1, FPS, HDR, VSync…). No se reutilizó tal cual el `values-es` heredado (tenía errores como
  "hostal" por *host*, mezcla ordenador/equipo/PC y ratón/mouse, y referencias a GFE/Moonlight).
- `values-es/` eliminado. 46 cadenas sin uso eliminadas (restos de TV, pantalla externa, ayuda antigua, búsqueda de
  preferencias…). Corregidos dos errores heredados del XML (una `s` suelta tras `</string>`). Las cadenas con espacio final
  ahora van entre comillas: antes Android recortaba el espacio ("Nombre:Xbox").
- Textos fijos movidos a recursos: avisos HDR/decodificador de `Game`, mensajes de `NvConnection` (también los que
  citaban GeForce Experience), diálogo de configuración de los controles en pantalla, "OK", emulación de ratón, etiquetas
  del manifiesto, `contentDescription` de perfiles, teclas del teclado completo (Supr, Intro, Mayús, Inicio, Fin, RePág, AvPág…).
- `ComputerDetails`, `NvApp` y `HostHttpResponseException` (capa `nvstream`, sin `Context`) se traducen en el propio código.
- Marca: "Artemis/Moonlight" → PULSAR en todos los textos visibles; etiquetas internas de `WifiLock`/`MulticastLock`.
  Siguen con el nombre heredado solo identificadores internos (`ArtemisApplication`, etiqueta del portapapeles, namespace del seekbar).
- Retirada la rama de HDR para el firmware roto de NVIDIA SHIELD TV (`isShieldAtvFirmwareWithBrokenHdr`, solo TV).
- `androidResources.localeFilters = ["es"]`: descarta las traducciones de AndroidX/Material a otros ~90 idiomas.
  Medido en el APK arm64 de depuración: `resources.arsc` pasa de 1 476 084 a 759 744 bytes (−49 %).
- Limitación: en un teléfono configurado en otro idioma, los textos del propio sistema (p. ej. botones estándar de algunos
  diálogos de preferencias) siguen el idioma del sistema. Resuelto en la decisión 2 (ver abajo).

**Verificación**
- `assembleDebug` correcto: dos APK (`arm64-v8a`, `armeabi-v7a`), cada uno solo con su `lib/`; locales del APK: solo `es`.
- Comprobación con parser XML: ninguna cadena referenciada sin definir; mismas claves que la base salvo las retiradas a propósito.
- Tests unitarios: **50/50** (antes 46/51).

### Decisiones tras la Fase 4 (aprobadas 2026‑12‑13)
1. **Registros de rendimiento solo locales.** Se retira "Compartir registros de rendimiento", que enviaba los datos por
   correo a `artemistics.logs@gmail.com` (dirección de terceros heredada de Artemis). Ahora "Exportar registros de
   rendimiento" abre el selector del sistema (`ACTION_CREATE_DOCUMENT`) y guarda `pulsar_rendimiento.txt`, legible y en
   español, donde elija el usuario. Nada sale del dispositivo. `provider_file_paths.xml` se reduce a la única ruta en uso
   (caché externa); antes exponía todo el almacenamiento externo, `files/` y `cache/`.
   La tasa se guarda como "FPS" (antes "hz", era la tasa de fotogramas pedida).
2. **Español forzado.** `ArtemisApplication` llama a `AppCompatDelegate.setApplicationLocales("es")`: en API 33+ lo guarda
   el sistema como idioma de la app; en API 26–32 AppCompat lo aplica a cada `AppCompatActivity` (todas las de la app).
   Así también salen en español los textos del sistema y de AndroidX en teléfonos configurados en otro idioma.

### Fase 5 — Telemetría

Objetivo: medir antes de optimizar. **No cambia el comportamiento de la transmisión** (ritmo de fotogramas, colas,
drenado *latest‑only* y umbrales siguen igual); solo se añade medición.

**Piezas** (paquete `com.limelight.pulsar.telemetry`, sin dependencias nuevas)
- `StreamTelemetry`: colector de la sesión. Lo alimentan el hilo de red, el de renderizado, el Choreographer y los avisos
  de MediaCodec. Un único monitor, sin asignaciones al registrar; todo se acumula a la vez en la ventana de 1 s y en la
  sesión (base de los informes de sesión de la Fase 7). Anillo de 64 entradas PTS → instante de entrada/salida del
  decodificador (idea del `DecodeLatencyTracker` de Perigee, IlFlacco; implementación propia).
- `Histogram`: cubos fijos de 0,1 ms (0–100 ms + desbordamiento) para p50/p95/p99; media y máximo exactos.
- `TelemetryMonitor`: hilo propio a 1 Hz con prioridad baja. Cierra la ventana, muestrea el sistema, formatea el panel y
  recibe los avisos de presentación. El hilo de decodificación ya no formatea texto.
- `MediaCodecDecoderRenderer`: toda liberación de búfer de salida pasa por `renderOutput`/`dropOutput`/`releaseWithPolicy`,
  que cuentan. Se eliminan `VideoStats`, `TrafficStatsHelper`, el mapa `enqueueNsByPtsUs` (defecto 4) y el código muerto
  `USE_FRAME_RENDER_TIME`. El aviso al terminar, el registro de rendimiento y el texto de diagnóstico de fallos leen del colector.

**Métricas del panel** (sin marca = medido · ≈ = estimado · — = no disponible)

| Métrica | Tipo | Definición / fuente |
|---|---|---|
| FPS recibidos | medido | fotogramas completos entregados por moonlight-common-c (`submitDecodeUnit`) |
| FPS decodificados | medido | búferes de salida obtenidos de MediaCodec |
| FPS presentados | medido¹ | avisos `OnFrameRenderedListener` (fotograma en la superficie). Sin avisos: ≈ búferes liberados para mostrarse |
| Perdidos (red) | medido | huecos en la numeración de fotogramas |
| Descartados | medido | `releaseOutputBuffer(…, false)`: ritmo de fotogramas, cola o drenado |
| Repetidos | estimado¹ | huecos entre presentaciones > 1,5 × max(periodo del stream, periodo de pantalla) |
| RTT y variación | medido (ENet) | canal de control. **No es latencia de entrada a pantalla** (el panel lo indica) |
| Llegada ± | medido | desviación típica del intervalo entre fotogramas completos |
| Bitrate de vídeo | medido | bytes de los fotogramas recibidos / tiempo |
| Pérdida de paquetes | no disponible | moonlight-common-c no la expone (ver pendientes) |
| Procesamiento en el host | medido por Apollo | campo de cada fotograma, 0,1 ms |
| Decodificación p50/p95/p99 | medido | `queueInputBuffer` → búfer de salida disponible, resolución 0,1 ms |
| Presentación p50/p95 | medido¹ | búfer de salida disponible → aviso de presentación |
| Estado del decodificador | medido | nombre, recuperaciones del códec en la ventana, fotogramas en cola de common-c |
| Frecuencia de pantalla | medido | `Display.getRefreshRate()` cada segundo |
| CPU | medido | `Process.getElapsedCpuTime()` / (tiempo × núcleos): solo este proceso |
| Estado térmico | medido (API 29+) | `PowerManager.getCurrentThermalStatus()` |
| Temperatura | medido | batería (`ACTION_BATTERY_CHANGED`). La de CPU/SoC no es accesible para apps |

¹ Los avisos de presentación solo se activan con el panel o el registro de rendimiento encendidos, para no tocar la ruta
por defecto. Android puede agruparlos o retrasarlos, pero la marca de tiempo es la del sistema. Hay que contrastarlos con
`dumpsys SurfaceFlinger --latency` en el dispositivo de referencia (Fase 8).

**Otros cambios**
- Modo compacto: RTT · decodificación p50 · FPS presentados · perdidos · bitrate. El "ancho de banda" de `TrafficStats`
  (todo el tráfico de la app) se sustituye por el bitrate de vídeo medido.
- Panel completo con fuente monoespaciada y fondo más opaco (`activity_game.xml`).
- Registro de rendimiento: la mejor ventana se elige con `round(FPS recibidos) ≥ FPS pedidos`. Antes, `(int) 119,8 == 120`
  casi nunca se cumplía a 120 FPS. El valor se guarda con punto decimal: con el idioma español, `"2,10"` se comparaba
  como 210 en `PerformanceDataTracker`.
- La decodificación media del aviso al terminar es ahora una media real. Antes dividía entre todos los fotogramas
  recibidos, también los que no tenían muestra, así que salía más baja de lo real.

**Verificación**
- `assembleDebug` correcto; tests unitarios **54/54**. Nuevos: `StreamTelemetryTest` (histograma, colector y formato con
  sus marcas) y `PerformanceDataTrackerTest`.
- Coste del colector: 20–40 ns por fotograma (5 registros + cierre de ventana), microbenchmark en la JVM de escritorio
  (JDK 21), un solo hilo. No es una medida en el teléfono; queda pendiente medirlo en ART en la Fase 6.
- **Sin validar en dispositivo**: no había teléfono conectado. Pendiente comprobarlo con el S24 Ultra.

### Funciones: acceso rápido al teclado de PC y sensibilidad del panel táctil (2026‑12‑13)

**Qué había (heredado)**
- Teclado de PC completo: `KeyBoardLayoutController`, capa superpuesta sobre el stream, así que no cambia la resolución
  ni el escalado. Se abría desde "Menú avanzado" o con el gesto de 4 dedos. Las combinaciones ya funcionaban: se mantiene
  la modificadora con un dedo, o se bloquea con una pulsación larga si las modificadoras fijas están activas.
- Panel táctil del DualSense/DualShock como cursor: con el puntero capturado, Android lo entrega como `SOURCE_TOUCHPAD`,
  que va a `TrackpadContext`, escalado por `trackpadSensitivityX/Y`. Ese valor solo se leía al empezar la sesión.

**Cambios**
- **Acceso rápido** (`quickAccessBar`, arriba a la derecha y arrastrable): dos botones, "Teclado de PC" (se resalta
  mientras el teclado está abierto) y "Sensibilidad del panel táctil". Se puede desactivar en Ajustes ("Acceso rápido",
  activado por defecto). Los botones no toman el foco, así que el mando sigue yendo al juego.
- **Panel de sensibilidad** flotante, que se mueve desde su cabecera. Rango 10–300 % en pasos de 5 %.
  - Se aplica al momento con `TrackpadContext.setSensitivity`, sin recrear contextos ni reconectar.
  - Se guarda al soltar el slider (`PreferenceConfiguration.saveTrackpadSensitivity`).
  - Conserva el signo de cada eje, de modo que la inversión configurada en Ajustes se mantiene.
  - En Ajustes el rango pasa de ±200 a ±300 y el paso de 10 a 5, para que coincidan.
- **Con mando**: el menú del juego (doble pulsación mantenida de Start) tiene ahora "Teclado de PC (completo)" y
  "Sensibilidad del panel táctil" en el menú principal. "Mostrar teclado en pantalla" pasa a llamarse
  "Teclado de Android (escribir texto)" para no confundirlo con el teclado de PC.
- **Defecto corregido (heredado)**: si se cerraba el teclado de PC con una tecla pulsada o una modificadora bloqueada,
  el PC se quedaba con esa tecla pulsada. Ahora `KeyBoardLayoutController` registra lo enviado y suelta lo pendiente
  al ocultarse, también al entrar en PiP.
- **Refactor**: el código duplicado de arrastrar/pulsar de los botones flotantes (menú y zoom) pasa a `ui/DragClickListener`,
  que también usan los nuevos controles. El comportamiento es el mismo: umbral de 5 px y límite dentro de la pantalla.
- Iconos `ic_pc_keyboard` e `ic_touchpad_cursor` de Material Icons (Apache 2.0).

**Límites**
- El slider afecta al panel táctil cuando mueve el cursor del PC a través de PULSAR (puntero capturado). No cambia nada
  si el panel se reenvía al PC como panel táctil del mando ni en el modo de cursor local.
- Si el perfil activo define su propia sensibilidad, al iniciar la siguiente sesión manda la del perfil. El valor se
  guarda en la configuración base, como el resto de escrituras.
- Con mando, el teclado y el panel se abren desde el menú, pero las teclas y el slider se usan por tacto.

**Verificación**
- `assembleDebug` correcto; tests unitarios **60/60**. Nuevos:
  - `TrackpadContextSensitivityTest`: el cambio se aplica al siguiente movimiento y la sensibilidad negativa sigue
    invirtiendo el eje.
  - `KeyBoardLayoutControllerTest`: abrir/cerrar con aviso de visibilidad, orden de Ctrl+A, liberación al cerrar con
    teclas pulsadas o con Ctrl bloqueada.
- Las dos pruebas de liberación fallan si se quita la corrección (comprobado por mutación).
- **Sin validar en dispositivo**: no había teléfono conectado.

**Corrección (2026‑12‑13): la sensibilidad no tenía efecto con un DualSense**
- Android junta mando y panel táctil en un solo dispositivo (`KEYBOARD | GAMEPAD | MOUSE | TOUCHPAD | JOYSTICK |
  SENSOR`, visto en el S24).
- Por defecto, `ControllerHandler.tryHandleTouchpadEvent` envía el panel al PC como panel del mando virtual, en
  coordenadas absolutas. La sensibilidad la decide el PC (por ejemplo, Steam) y nunca pasa por `TrackpadContext`.
- El panel flotante incluye ahora la casilla "Mover el ratón del PC con esta sensibilidad" (`gamepadTouchpadAsMouse`).
  Se aplica al momento y se guarda.
- Con la casilla activa, los eventos van a `TrackpadContext`, que sí aplica la sensibilidad. Sin ella, el slider queda
  deshabilitado y el texto lo explica.

### Fase 6 — Optimización (P0) medida en dispositivo (2026‑12‑13)

**Cambios**
- Defecto 1: se respeta el "Ritmo de fotogramas" elegido. El valor por defecto pasa de "Mínima latencia" (que antes
  se ignoraba y se forzaba "Equilibrado") a **"Equilibrado"**, que es el modo medido.
- Defecto 2: fuera el drenado *latest‑only*. Presentaba fotogramas por su cuenta, en paralelo al Choreographer, y
  asignaba un `BufferInfo` en cada vuelta del bucle.
- Defecto 3: fuera el "watchdog C2". Solo se ejecutaba al cerrar la sesión.
- Defecto 5: fuera el campo `forceTightThresholds` y su lectura por reflexión. Nada lo activaba.
- Defecto 6: las opciones NVIDIA/MediaTek ya no se añaden en todos los intentos, así que siempre se llega al intento sin
  opciones y el bucle termina.
- Defecto 7: la frecuencia de pantalla se relee una vez por segundo en el hilo de render.
- Defecto nuevo, en "Mínima latencia": antes de presentar, el drenado esperaba hasta 2 ms por si llegaba otro
  fotograma. Ahora no espera (`dequeueOutputBuffer(info, 0)`), igual que Moonlight. **Sin medir.**
- Eliminado código muerto del hilo de render: la media de llegada que nunca se leía, un `isC2Decoder` sin uso y otros.
- Telemetría:
  - Una línea `clave=valor` por segundo en logcat (`PULSAR_TEL`) cuando el panel o el registro están activos.
  - El aviso de presentación de MediaCodec se activa también si se enciende el panel durante la sesión. Antes solo
    se activaba si el panel estaba encendido al empezar.

**Método**
- Dispositivo: S24 Ultra (Android 17, `c2.qti.hevc.decoder.low_latency`), por Wi‑Fi.
- Host: PC‑Lalo con Apollo, 1280×720 a 60 FPS, HEVC, ~7 Mbps, el mismo vídeo en movimiento. Unos 3 minutos por sesión.
- Build *release* firmado con la clave de depuración local. El debug compila el código nativo sin optimizar.
- Fuentes de datos:
  - SurfaceFlinger (`dumpsys SurfaceFlinger --timestats`), por capa e independiente de la app.
  - La telemetría propia (`PULSAR_TEL`).
- Scripts en `tools/bench/` (`analyze.py`, `tsanalyze.py`).

**Resultados (A = base de la Fase 5; B = esta fase, modo Equilibrado)**

| Métrica | A | B |
|---|---|---|
| Fotogramas descartados por SurfaceFlinger | 10,30 % (1546/15016) | **0,03 %** (4/14453) |
| Intervalos ≥ 24 ms entre presentaciones (repetición/salto) | 11,96 % | **1,55 %** |
| Intervalo entre presentaciones p95 | 33 ms | **16 ms** |
| Cola → pantalla (post2present), mediana | 31 ms | 31 ms |
| Decodificación, mediana de p50 | 5,75 ms | 5,85 ms |
| CPU del proceso, mediana | 7,7 % | 7,5 % |
| Descartes de la propia app | 36 | 5 |

Conclusión: en Equilibrado la fluidez mejora mucho y la latencia no cambia. El consumo de CPU y la decodificación
quedan dentro del ruido.

**Sin medir / pendiente**
- Modo "Mínima latencia", con la corrección de los 2 ms. Hubo una sesión preliminar corta, sin control del contenido:
  - cola → pantalla de 23 ms (frente a 31 ms);
  - pero 13,8 % de intervalos ≥ 24 ms y 5,2 % de descartes.
  
  No basta para concluir nada.
- La pantalla trabajó a **60 Hz** con el stream de 60 FPS, por el voto `setFrameRate` de la superficie. Los 31 ms de
  cola → pantalla son unos 2 vsync a 60 Hz. Mantener 120 Hz podría bajar esa latencia, pero hay que medirlo.
- Ports P1 (ADPF, `KEY_LOW_LATENCY` tras `start()`, `setProducerThrottlingEnabled` en Android 17+) sin empezar.

### Fase 7 — Funciones: perfiles, diagnósticos e informes (2026‑12‑13)

**B. Perfiles de rendimiento** (Ajustes → Vídeo → "Perfil de rendimiento")

Los perfiles solo tocan ajustes del cliente: el ritmo de fotogramas y las opciones de baja latencia del decodificador.

| Perfil | Ritmo de fotogramas | Ultra baja latencia | LFR |
|---|---|---|---|
| Estable | Máxima fluidez | no | no |
| Equilibrado (por defecto) | Equilibrado | no | no |
| Baja latencia | Mínima latencia | sí | no |
| Personalizado | lo que elija el usuario | ídem | ídem |

- **Capacidades del dispositivo y del servidor:**
  - "Ultra baja latencia" son claves de proveedor. `MediaCodecHelper` solo las aplica si el decodificador las
    reconoce y, si la configuración falla, reintenta sin ellas.
  - Resolución, FPS y bitrate siguen siendo los elegidos, porque dependen del servidor y de la red.
  - No hay cambios de protocolo.
- Con un perfil distinto de Personalizado, los tres ajustes individuales quedan deshabilitados en Ajustes.
- `Equilibrado` es la configuración medida en la Fase 6. Coincide con los valores por defecto anteriores.
- `Estable` y `Baja latencia` **no están medidos**.
- `checkbox_forceTightThresholds`: se quita el ajuste huérfano. No hacía nada desde la Fase 6.

**C, D, E. Informe de sesión** (Ajustes → Estadísticas → "Informes de sesión")

Al terminar cada sesión con vídeo se guarda un informe de texto. Se guarda solo en el dispositivo, en
`filesDir/informes_sesion` (los 20 últimos). Se puede ver y exportar en `.txt`.

El informe se construye así:
- `SessionReport` agrega cada tick de 1 Hz de `TelemetryMonitor`.
- Los segundos de arranque, antes del primer fotograma, no cuentan.
- La consulta del RTT de ENet pasa a hacerse en cada tick, también sin el panel activo. Es una lectura con mutex del
  estado del peer.

Contenido del informe:
- **Red:**
  - RTT y su variación (estimación de ENet, 1 muestra/s): media, p50, p95 y máximo.
  - Fotogramas perdidos, eventos de pérdida y segundos con pérdidas.
  - **Pausas de vídeo**: huecos de 500 ms o más entre fotogramas completos, y el mayor hueco. Es un contador nuevo
    en `StreamTelemetry`.
  - Avisos `CONN_STATUS_POOR`. Se cuentan aunque los avisos estén ocultos.
  - FPS y bitrate recibidos por segundo: media, mínimo y máximo.
  - Variación de llegada y reensamblado.
- **Pantalla:**
  - Frecuencias disponibles a la resolución actual y la frecuencia elegida.
  - Frecuencia observada: mínimo, máximo y cambios.
  - Fotogramas presentados, repetidos y descartados.
  - Salida → pantalla.
- **Decodificación:** media, p50, p95, p99 y máximo. Procesado en el host y recuperaciones del decodificador.
- **Sistema:** CPU de la app (media y máximo), estado térmico máximo y segundos en severo o peor.
- **Anomalías:**
  - pérdidas;
  - avisos de conexión;
  - pausas;
  - segundos con FPS por debajo del 90 % del objetivo;
  - recuperaciones;
  - descartes o repeticiones > 1 %;
  - cambios de frecuencia;
  - frecuencia insuficiente o no múltiplo del FPS (mismo criterio que `isRefreshRateGoodMatch`);
  - estado térmico severo.

Límites honestos:
- Presentados y repetidos solo se miden con el panel o el registro de rendimiento activos (avisos de MediaCodec). Sin
  ellos, el informe dice "no medida".
- El RTT es la estimación suavizada de ENet en el canal de control. No es un ping del vídeo.
- Las pausas y los FPS bajos pueden deberse a contenido estático, según cómo envíe el servidor. El informe lo advierte.
- No hay contador nativo de paquetes perdidos. Las pérdidas se cuentan por fotogramas, a partir de los huecos de
  numeración. Contar paquetes exige tocar moonlight-common-c (pregunta pendiente).
- Sin probar en una sesión real de streaming, por petición del usuario. Lo cubren los tests de unidad y de Robolectric
  (agregación, anomalías, almacén, pausas, perfiles y la pantalla de Ajustes real). En el S24, el APK release
  instalado arranca la pantalla principal sin fallos; los Ajustes no se pueden abrir por adb (actividad no exportada).

### Optimización adicional y limpieza (2026‑12‑13)

**Optimizaciones (sin medir: desactivadas o detrás de una opción)**
- **"Mantener la frecuencia alta de la pantalla (experimental)"**, desactivada por defecto.
  - La causa: el renderer de Artemis vota los FPS del stream con `setFrameRate` al configurar el decodificador. Ese
    voto llega después del de `Game.surfaceChanged()`, que con la lógica de Moonlight pide la frecuencia más alta
    compatible, salvo que se active "Permitir bajar la frecuencia".
  - Como gana el último voto, con 60 FPS la pantalla bajaba a 60 Hz (se vio en la Fase 6).
  - La opción omite el voto del renderer. El valor que se envía al servidor (`clientRefreshRateX100`) no cambia.
- **Ultra baja latencia:** además de la clave de configuración, envía `PARAMETER_KEY_LOW_LATENCY` con
  `setParameters` después de `start()` (Android 11+). Si el decodificador no lo admite, lo ignora.
- **Descartado: ADPF.**
  - El trabajo de CPU propio por fotograma es inferior a 1 ms; la decodificación es por hardware y ADPF no la
    acelera.
  - Si se informa de trabajo muy por debajo del objetivo, el sistema puede bajar la frecuencia de la CPU y alargar
    ese trabajo.

**Limpieza (sin cambio de comportamiento)**
- `Game`: quitado el `SurfaceView.setFrameRate` por reflexión. El método no existe en los SDK 36 y 36.1, así que
  siempre fallaba en silencio.
- Quitados `ByteBufferDescriptor`, 5 métodos privados y 17 campos sin uso.
- Quitado `StreamConfiguration.enableUltraLowLatency`: se asignaba pero nunca se leía. Ultra baja latencia nunca se
  enviaba al servidor y sigue sin enviarse.
- Quitadas 3 ramas para Android < 8 (minSdk 26).
- Quitados 9 recursos sin uso. `UnusedResources` de lint queda en 0.
- `lint.xml`: quitado un id desconocido. El texto con "%" se marca con `formatted="false"`.
- La release ya pasa por R8 (`minifyEnabled`), que descartaba el código muerto, así que esta limpieza no cambia el
  rendimiento. Es mantenimiento.

### Diseño: tema oscuro minimalista (2026‑12‑13)
- **Un solo tema:** `Theme.Pulsar` (Material 3 oscuro) con paleta propia en `values/colors.xml`:
  - fondo casi negro;
  - superficies escalonadas;
  - texto claro;
  - un único acento cian (`pulsar_accent`).
  
  `values-v29` solo añade `forceDarkAllowed`. `SettingsTheme` hereda de `AppTheme` en todas las versiones.
- **Diálogos de `android.app.AlertDialog`** (menú del juego, errores, informes): `android:alertDialogTheme` apunta a
  `PulsarFrameworkDialog`, con esquinas de 24 dp, borde fino y botones en el color de acento.
- **Pantalla de PCs:**
  - barra superior con iconos de 48 dp tintados y la marca "PULSAR";
  - tarjetas de PC con `MaterialCardView` (18 dp, borde fino, sin sombra);
  - pulsación con un selector de la misma forma que la tarjeta (`bg_grid_selector`), así la tarjeta no captura los
    clics del `GridView`.
- **Apps:** tarjetas con el mismo estilo y título más sobrio.
- **Perfiles y "añadir PC":** colores del tema en lugar de valores fijos.
- **En el juego:**
  - paneles, botón flotante y acceso rápido con la misma paleta (el estado activo pasa de verde al acento);
  - estadísticas y avisos con fondo redondeado.
- `PcView.noPcFoundLayout` pasa a ser `View`, porque el layout de búsqueda ahora es un `LinearLayout`.
- Quitada la dependencia explícita `androidx.cardview`: ya no se usa directamente y la trae Material.
- Verificación:
  - `LayoutInflationTest` infla todos los layouts con `AppTheme`;
  - capturas en el S24 de la pantalla de PCs y de la lista de apps;
  - los Ajustes y el menú del juego no se revisaron en capturas.

### Build de producción (2026‑12‑13)
- La release se firma con una clave propia, `key/pulsar-release.jks` (RSA 4096, alias `pulsar`, CN=PULSAR).
  `build.gradle` la lee de `keystore.properties` en la raíz del repo.
- Los dos archivos están en `.gitignore`. Sin ellos, la release sale sin firmar, como antes.
- **Hay que guardar una copia de seguridad de los dos.** Si se pierden, las actualizaciones ya no se instalarán
  encima de la app publicada.
- Las APK firmadas antes con la clave de depuración no se pueden actualizar con esta: hay que desinstalar una vez.
- `gradlew clean` falla en ndk-build (`libopus: LOCAL_SRC_FILES points to a missing file`); `assembleRelease`
  sin `clean` funciona.

## 9. Problemas conocidos

### Entorno de compilación
- `ndk-build` no admite espacios en rutas: el SDK/NDK **y** el proyecto deben estar en rutas sin espacios
  (p. ej. `C:\Android\Sdk` y `C:\dev\pulsar`). Alternativa temporal: `subst` a una letra de unidad.
- Gradle 8.13 requiere JDK 17–21 para ejecutarse (con JDK 24 falla con `Type T not present`).

### Hallazgos para fases posteriores
- **Fondo de `StreamBaseTheme`**: `values/` decía "transparente para evitar overdraw", pero `values-v24` lo anulaba
  siempre con negro. Se conserva el negro (comportamiento real). Probar transparente midiendo en la Fase 6.
- **Prueba de red**: `ServerHelper.CONNECTION_TEST_SERVER` usa el servidor público de pruebas de Moonlight.
  Funciona; se documenta como dependencia externa.
