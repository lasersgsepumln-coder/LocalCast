# LocalCast

Aplicación Android nativa para **transferencia directa de archivos y mensajería local cifrada** entre dispositivos cercanos, sin Internet, sin cuentas, sin Firebase y sin servidores externos. Parte del ecosistema offline junto a **Localify** y **localTube**.

## Características principales

- **Cercanos (mDNS/DNS-SD + Wi-Fi Direct opcional):** descubrimiento real mediante `NsdManager` (`_localcast._tcp.`), animación de radar, estado TLS en tiempo real, reconexión a dispositivos vinculados, emparejamiento por **código QR** (ZXing offline), código de **6 dígitos** o IP/puerto manual (útil si el router aísla clientes). Sin dispositivos simulados.
- **Mensajería local cifrada:** conversaciones individuales con burbujas, hora, indicador de entrega (ACK real), historial local en **Room**, **modo temporal / persistente por conversación**, eliminación de chats y **mensajes con múltiples archivos adjuntos**.
- **Modo difusión:** envío simultáneo de mensajes y archivos a varios dispositivos conectados con confirmación de recepción individual por destinatario.
- **Transferencia real de archivos (TCP + TLS):** selector nativo de Android (**Storage Access Framework**, sin permisos amplios de almacenamiento), soporte para APK, ZIP, PDF, imágenes, videos, audio y documentos, progreso real en tiempo real, velocidad (`MB/s`), tiempo estimado restante (ETA), cancelación, reintento, carpeta de destino configurable y validación **SHA-256** extremo a extremo.
- **Seguridad:** certificado ECDSA P-256 autofirmado generado en cada dispositivo, **TLS 1.3** (respaldo TLS 1.2), fijación de huella SHA-256 (TOFU + confirmación mutua de 6 dígitos), aceptación/rechazo manual de archivos entrantes, sanitización de nombres de archivo y **advertencias explícitas antes de abrir cualquier APK recibida** (sin instalación ni ejecución automática).
- **Ajustes y personalización:** nombre visible, icono/avatar, tema **Oscuro / Claro / Automático**, 4 colores de acento (morado eléctrico por defecto), notificaciones locales, carpeta SAF de recepción, visibilidad, autodescubrimiento, Wi-Fi Direct, limpieza de historial/temporales y documentación del protocolo.

## Arquitectura modular

```text
app/src/main/java/com/example/
├── LocalCastApplication.kt         # Contenedor de inyección manual
├── MainActivity.kt                 # Edge-to-edge host Activity
└── localcast/
    ├── core/
    │   ├── crypto/LocalTlsManager.kt          # Certificados ECDSA P-256 y TLS 1.3/1.2
    │   ├── data/
    │   │   ├── db/                            # Room Entities, DAOs y Database
    │   │   ├── preferences/SettingsDataStore.kt
    │   │   └── repository/LocalCastRepository.kt
    │   ├── model/
    │   │   ├── Models.kt                      # Modelos de dominio inmutables
    │   │   └── ProtocolContract.kt            # Contrato de protocolo v1 multiplataforma
    │   ├── network/
    │   │   ├── FileStorageHelper.kt           # SAF, SHA-256 y formateadores
    │   │   ├── LocalCastNotifier.kt           # Canales y notificaciones locales
    │   │   ├── LocalNsdDiscoveryManager.kt    # Descubrimiento mDNS/DNS-SD
    │   │   ├── LocalTransportEngine.kt        # Servidor/cliente TCP+TLS y streaming
    │   │   ├── PeerConnection.kt              # Tramas JSON + fragmentos binarios
    │   │   ├── QrCodeGenerator.kt             # Generación QR offline (ZXing)
    │   │   └── WifiDirectManager.kt           # Alternativa Wi-Fi Direct
    │   └── service/LocalCastForegroundService.kt
    └── ui/
        ├── LocalCastApp.kt                    # Shell adaptable (NavigationBar / NavigationRail)
        ├── LocalCastViewModel.kt              # Estado reactivo con StateFlow
        ├── components/LiquidGlassComponents.kt
        ├── dialogs/PairingDialogs.kt
        └── screens/
            ├── NearbyScreen.kt
            ├── MessagesScreen.kt
            ├── TransfersScreen.kt
            └── SettingsScreen.kt
```

## Protocolo LocalCast v1 (Windows / Linux / Android)

Diseñado para permitir clientes futuros en escritorio sobre la misma LAN:

1. **Descubrimiento:** mDNS/DNS-SD con servicio `_localcast._tcp.` y registros TXT: `v`, `id`, `name`, `os`, `av`, `fp`, `port`.
2. **Transporte:** Socket TCP cifrado con **TLS 1.3 / 1.2** (puerto preferido `48250`, respaldo dinámico).
3. **Emparejamiento:** `HELLO` seguido de `PAIR_REQUEST` / `PAIR_RESPONSE` con código SAS de 6 dígitos y fijación de huella SHA-256 del certificado X.509.
4. **Tramas binarias:**
   - 4 bytes `uint32` big-endian con la longitud del encabezado JSON (`<= 1 MiB`).
   - Encabezado UTF-8 JSON con `v`, `type`, `id`, `ts` y campos específicos.
   - Si `type == "FILE_CHUNK"`, inmediatamente siguen `byteCount` bytes crudos (64 KiB por fragmento).
5. **Tipos de mensaje:** `HELLO`, `PAIR_REQUEST`, `PAIR_RESPONSE`, `TEXT_MESSAGE`, `MESSAGE_ACK`, `BROADCAST_MESSAGE`, `BROADCAST_ACK`, `FILE_OFFER`, `FILE_DECISION`, `FILE_CHUNK`, `FILE_COMPLETE`, `FILE_CANCEL`, `HEARTBEAT`, `DISCONNECT`.

## Nota de compatibilidad y permisos

- Compatible desde **Android 7.0 (`minSdk 24`, cubriendo Android 9–17 completo)** hasta **Android 17 (`targetSdk 37`)**.
- **Sin `READ_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE` / `READ_MEDIA_*`:** se utiliza exclusivamente **Storage Access Framework** y almacenamiento propio de la aplicación.
- **Instalación de APK:** por seguridad y cumplimiento con Google Play Creator Program, la aplicación **no declara `REQUEST_INSTALL_PACKAGES`** ni invoca instaladores automáticos. Cuando se recibe un `.apk`, LocalCast verifica su SHA-256, muestra una advertencia de seguridad y permite abrir la carpeta destino para revisión manual.
- **Escaneo QR con cámara:** la app genera códigos QR reales offline y permite conectar pegando el enlace `localcast://pair?...` o ingresando IP/puerto/código de 6 dígitos manualmente (sin requerir permiso de cámara).

## Cómo compilar

```bash
# APK de depuración
./gradlew :app:assembleDebug

# APK de lanzamiento (requiere variables de firma KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD)
./gradlew :app:assembleRelease
```

### Compilar y publicar APK desde GitHub (sin guardar keystore)

El repositorio incluye el workflow `.github/workflows/build-apk.yml`:
- En cada `push` a `main`/`master` (o ejecución manual desde **Actions**), genera una `debug.keystore` temporal solo durante la compilación y publica `LocalCast-debug-apk` como artefacto descargable.
- Al subir un tag de versión (por ejemplo `git tag v1.0.0 && git push origin v1.0.0`), también crea automáticamente un **GitHub Release** con el archivo `app-debug.apk` adjunto.

