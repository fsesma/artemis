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
| 1 | `framePacing` forzado a BALANCED: se ignora el ajuste del usuario | `Game.java` (bloque "latency profile selection") |
| 2 | Drenado *latest‑only* activo por defecto: compite con el Choreographer; pérdida autosostenida de frames tras un hipo | `MediaCodecDecoderRenderer.java` (`LATEST_ONLY_LOW_LATENCY`) |
| 3 | Watchdog C2 fuera del bucle: nunca actúa; `flush()` inútil al cerrar | `MediaCodecDecoderRenderer.java` (`WATCHDOG_C2_SLEEP`) |
| 4 | `enqueueNsByPtsUs` usado desde dos hilos sin sincronización; claves en ms | `MediaCodecDecoderRenderer.java` |
| 5 | Lectura por reflexión de `forceTightThresholds`, que nadie usa | `Game.java` |
| 6 | Bucle de configuración del decoder sin límite (bloques NVIDIA/MTK) | `MediaCodecHelper.setDecoderLowLatencyOptions` |
| 7 | Frecuencia de pantalla leída una sola vez | `MediaCodecDecoderRenderer.startRendererThread` |
| 8 | Overlay: "pérdida de paquetes" muestra pérdida de frames; tiempos en ms enteros; formateo en el hilo de decodificación | `MediaCodecDecoderRenderer.submitDecodeUnit` |

## 6. Ports planificados

| Prioridad | Cambio | Origen |
|---|---|---|
| P0 | Corregir defectos 1, 2, 3, 5, 7 | Super Artemis `f2e8ebff` (parcial) |
| P0 | Acotar bucle del decoder (defecto 6) | Super Artemis `f2e8ebff` |
| P0 | Medición de decodificación thread‑safe y sub‑ms (defecto 4) | Perigee `DecodeLatencyTracker` |
| P1 | Actualizar moonlight-common-c a upstream + commits Apollo | moonlight-stream/moonlight-common-c |
| P1 | ADPF (`PerformanceHintManager`) | Perigee `AdpfHintSession` |
| P1 | Seguimiento de frecuencia con `DisplayListener` | Perigee `DisplayRateTracker` |
| P1 | Reaplicar `KEY_LOW_LATENCY` tras `start()` | Super Artemis `d5cb32f4` |
| P1 | Overlay fuera del hilo de decodificación; sin asignaciones por frame | Perigee `7bd7dd70`, `0a0982d8` |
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
