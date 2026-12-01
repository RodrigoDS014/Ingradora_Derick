# UTEZ Student Wallet & Access Control

Credencial estudiantil, monedero de cafetería y control de acceso en una sola app.
El alumno consulta su saldo, entra y paga con NFC o QR e inicia sesión con biometría; Control Escolar
administra alumnos, catálogo y terminales; los stickers NFC simulan torniquetes y cajas. El dinero es ficticio.

- **App móvil:** Android nativo, Kotlin y Jetpack Compose.
- **Servidor:** API REST en Spring Boot (Kotlin).
- **Base de datos:** PostgreSQL en Docker.
- **Sensores:** NFC, cámara (QR y fotografía) y biometría.

## Integrantes

| Matrícula | Nombre |
| --- | --- |
| 20253DS014 | Rodrigo Martinez Reyes |
| 20253DS025 | Angel Uriel Jacobo Uriostegui |

## Probar la aplicación

1. Abre **esta carpeta** en Android Studio y sincroniza Gradle.
2. Usa JDK 25 para Gradle e instala Android SDK 36 y Build Tools 36.0.0 si el IDE lo solicita.
3. Ejecuta el módulo `app` en un emulador o teléfono con Android 8.0 o posterior.
4. En la pantalla de inicio, el icono de **ajustes** (arriba a la derecha) abre el modo
   desarrollador: dirección del servidor, **Probar conexión**, uso sin servidor y herramientas de
   prueba. El icono de **llave** (abajo a la izquierda) rellena las cuentas de la tabla.

| Cuenta | Usuario | Contraseña de prueba |
| --- | --- | --- |
| Alumno activo | `20240001` | `Alumno123!` |
| Administrador | `admin` | `Admin123!` |
| Alumno inactivo | `20240002` | `Alumno123!` |

El alumno inicial tiene $185.00 MXN ficticios. Las cuentas creadas por administrador
empiezan con saldo cero y deben cambiar su contraseña temporal. Los cambios sobreviven
al reiniciar el servidor. Las contraseñas anteriores dejan de funcionar si las cambias.
Son cuentas exclusivas de prueba.

## Funciones implementadas

- Inicio de sesión con contraseña o biometría y navegación según rol; cambio de contraseña inicial.
- Credencial y monedero, saldo, estatus, historial y comprobantes del alumno.
- Entrada y pago leyendo una terminal con NFC o con su QR fijo; carrito de autoservicio.
- QR temporal del alumno (45 segundos, un solo uso) como respaldo.
- Control escolar: alta, consulta, edición, inactivación y baja lógica de alumnos; auditoría.
- Cafetería: alta, edición, disponibilidad y retiro de productos; cobro de mostrador.
- Fotografía con la cámara del dispositivo y recargas simuladas (sin datos bancarios reales).
- Panel web en la laptop: monitor en vivo, caja y validación de QR.

## Uso rápido

- **Biometría:** entrar con contraseña, abrir **Perfil → Activar biometría** y aceptar el diálogo.
  Después aparece **Entrar con biometría** en el inicio. **Cerrar sesión y olvidar acceso** la elimina.
- **QR del alumno:** **Inicio → Mostrar QR de acceso**, o **Cafetería → Preparar compra con mi QR**.
  El administrador lo escanea en **Terminales → Escanear QR con cámara** o en el panel web.
- **Administración:** en **Alumnos**, **Historial y cambios** muestra movimientos y autor de los
  cambios; **Restablecer clave** asigna una temporal y revoca sesiones y accesos biométricos.

## Ejecutar el servidor

Requiere Docker Desktop abierto y JDK 25. En PowerShell, desde la carpeta del proyecto:

```powershell
docker compose up -d --wait
```

```powershell
.\gradlew.bat -PbackendOnly :server:bootRun
```

La API queda en `http://127.0.0.1:8080`; estado: `http://127.0.0.1:8080/health`.
La primera vez crea las tablas (`server/src/main/resources/schema.sql`) y las cuentas de prueba.
PostgreSQL escucha en `127.0.0.1:5440` y conserva los datos en un volumen de Docker.
Para borrar todo y empezar de nuevo: `docker compose down -v` (elimina los datos).
Solo se permite un servidor por base de datos. Las sesiones y firmas QR viven en memoria:
al reiniciar el servidor hay que iniciar sesión otra vez. Los stickers vinculados se conservan.

Variables opcionales: `WALLET_HOST`, `PORT`, `WALLET_DB_URL`, `WALLET_DB_USER`, `WALLET_DB_PASSWORD`.

### Conectar el celular (laptop como servidor)

Activa **Depuración USB** en el teléfono, conéctalo y ejecuta:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8080 tcp:8080
```

En el modo desarrollador de la app usa `http://127.0.0.1:8080`.
Hay que repetir el comando si se desconecta el cable. En un emulador usa `http://10.0.2.2:8080`.

Por Wi-Fi (o el punto de acceso del celular), sin cable:

```powershell
$env:WALLET_HOST = '0.0.0.0'
```

```powershell
.\gradlew.bat -PbackendOnly :server:bootRun
```

Usa `http://IP_DE_LA_LAPTOP:8080` y permite el puerto en el firewall. Esta opción expone el
servidor a la red y viaja sin cifrar: úsala solo en una red de confianza. HTTP solo está
permitido en la compilación debug de Android.

## Terminales con stickers NFC

Cada sticker simula un lugar y el celular del alumno es su credencial y monedero.
Hay dos terminales iniciales (entrada y caja) y se pueden crear más.

**Preparación (administrador, con un celular con NFC):** en **Terminales → Grabar sticker**,
acercar el sticker de cada terminal.

**Torniquete:** el alumno abre **Inicio → Entrar con NFC o QR** y acerca su celular. Aparece
**Pase** y se registra la entrada, o **Acceso denegado** si está inactivo.

**Cafetería (mostrador):** la caja (panel web o **Terminales → Cobrar en esta caja**) elige
productos y pulsa **Enviar cobro**. El alumno abre su tarjeta de monedero, pulsa **Pagar en caja
con NFC o QR**, lee la caja, revisa el total y confirma con su huella (o con el botón si no hay
biometría disponible). El cobro vence en 5 minutos.

El sticker guarda un identificador aleatorio y el servidor solo conserva su SHA-256.
Se recomiendan etiquetas NTAG213/215. Un sticker puede copiarse y no demuestra presencia
física; ante esa sospecha se graba uno nuevo, que anula el anterior. La huella se verifica
en el teléfono.

## Panel web de la laptop

Con el servidor encendido, abre `http://127.0.0.1:8080/` e inicia sesión con la cuenta de
administrador. La laptop hace de cafetería y pantalla de monitoreo:

- **Monitor:** entradas, pagos y recargas, actualizados cada 2 segundos. Los intentos
  rechazados no se registran, así que solo se ven en el celular del alumno.
- **Validar QR (respaldo del NFC):** escanea con la cámara de la laptop o pega el código,
  revisa los datos y confirma el acceso o el cobro. La cámara solo funciona al abrir el panel
  como `localhost` o `127.0.0.1`.
- **Caja:** elige la caja y los productos, envía el cobro y espera a que el alumno acerque
  su celular al sticker.

## Respaldo sin NFC y autoservicio

- **QR fijo:** en el panel, **QR de terminales** muestra el de cada torniquete o caja. El alumno
  pulsa **Entrar con NFC o QR** o **Pagar en caja con NFC o QR** y luego **Escanear el QR de la terminal**.
  No anula los stickers. Puede fotografiarse, igual que un sticker puede copiarse.
- **Autoservicio:** el alumno arma su carrito y paga leyendo la caja. Si además hay un cobro del
  mostrador, la app pregunta cuál pagar.

## Conexión por Wi-Fi (sin cable)

1. Activa en Windows **Zona con cobertura inalámbrica móvil** y conecta el celular a esa red.
2. La primera vez, abre PowerShell **como administrador** y permite el puerto solo a la red local:

```powershell
New-NetFirewallRule -DisplayName "UTEZ Wallet 8080" -Direction Inbound -Protocol TCP -LocalPort 8080 -RemoteAddress LocalSubnet -Action Allow
```

3. Con Docker Desktop abierto, ejecuta en la carpeta del proyecto:

```powershell
powershell -ExecutionPolicy Bypass -File .\iniciar-wifi.ps1
```

4. En la app usa la dirección que muestra el script, normalmente `http://192.168.137.1:8080`.

Si Windows no permite activar la zona sin otra conexión, usa la zona Wi-Fi del celular y conecta
la laptop a ella. Al cambiar de dirección hay que activar la biometría otra vez.

## Endpoints

Prefijo `/api/v1` (excepto `/health`). Salvo los inicios de sesión, usan
`Authorization: Bearer <token>`. Contrato completo: `docs/openapi.yaml`.

| Método y ruta | Uso |
| --- | --- |
| `GET /health` | Estado del servidor |
| `POST /auth/login`, `/auth/logout`, `/auth/password` | Sesión y contraseña |
| `POST /auth/biometric`, `/auth/biometric/login`; `DELETE /auth/biometric/{id}` | Acceso biométrico |
| `GET /me`, `/me/movements`; `PUT /me/photo` | Perfil, historial y foto |
| `GET /catalog`; `POST /wallet/topups` | Catálogo y recarga simulada |
| `POST /orders`, `/orders/{id}/approve`, `/payments`; `GET /receipts/{id}` | Compras y comprobantes |
| `POST /tokens/access`, `/tokens/inspect`, `/tokens/access/redeem` | QR temporales |
| `POST /terminals/tap`, `/terminals/charges/{id}/pay`, `/terminals/pay-cart` | Leer una terminal y pagar en caja |
| `GET /admin/terminals/{id}/qr` | QR fijo de una terminal |
| `POST /access/simulate` | Acceso simulado (solo API) |
| `POST /admin/qr/decode` | Lectura de QR desde el panel |
| `GET, POST /admin/students`; `PUT, DELETE /admin/students/{id}` | Alumnos |
| `PATCH /admin/students/{id}/status`; `POST /admin/students/{id}/password` | Estatus y clave |
| `GET /admin/students/{id}/movements`; `GET /admin/movements`, `/admin/audit` | Historial, actividad y auditoría |
| `GET, POST /admin/terminals`; `PATCH /admin/terminals/{id}`; `PUT .../{id}/sticker` | Terminales |
| `GET, POST, DELETE /admin/terminals/{id}/charge` | Cobro de caja |
| `GET, POST /admin/products`; `PUT, DELETE /admin/products/{id}` | Catálogo de cafetería |

El modo **sin servidor** (en el modo desarrollador) guarda datos solo en el teléfono, separados
de los del servidor. El servidor funciona sin internet si el teléfono y la laptop comparten red.

## Recorridos para la exposición

**Alumno:** iniciar sesión → activar biometría → entrar con NFC → cafetería → armar carrito →
pagar leyendo la caja → confirmar con huella → revisar comprobante e historial.

**Control escolar:** entrar como administrador → registrar alumno → iniciar sesión con su
matrícula → cambiar contraseña temporal → volver a administrador → inactivar → comprobar
"Acceso denegado" → reactivar.

La guía completa antes de presentar está en `docs/GUIA_PRESENTACION.md`.

## Estructura

- `app/`: interfaz Compose, ViewModel y adaptadores local/HTTP.
- `shared/`: modelos, validaciones, autenticación, firma QR y transacciones.
- `server/`: API Spring Boot y persistencia transaccional en PostgreSQL.
- `docs/openapi.yaml`: contrato estructurado de la API.
- `docs/API.md`: permisos, estados y comportamiento de reintentos.
- `postman/`: colección local de regresión, sin conexión a workspace externo.

## Compilar y comprobar

```powershell
.\gradlew.bat :shared:test :server:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

Las pruebas del servidor necesitan la base de datos encendida (`docker compose up -d --wait`).
Solo backend, sin Android SDK: `./gradlew -PbackendOnly :shared:test :server:test`.
APK: `app/build/outputs/apk/debug/app-debug.apk`.
Reportes: `shared/build/reports/tests/test/` y `server/build/reports/tests/test/`.
La colección Postman puede importarse y ejecutarse contra un servidor de prueba.
Lee `postman/README.md` antes de ejecutarla: modifica saldo ficticio y crea un alumno de prueba.
Los resultados y el alcance de las comprobaciones realizadas están en `docs/VERIFICACION.md`.

## Pendientes y límites del prototipo

- La base es PostgreSQL local para una sola instancia del servidor; las reglas se ejecutan
  en memoria y cada operación se guarda en una transacción.
- Un rol de cafetería separado del administrador, si el equipo lo necesita.
- Con servidor **no hay acceso offline** ni sincronización de eventos: sin conexión no se
  autorizan operaciones.
- Expirar y consumir QR reduce la reutilización; una captura podría ser usada primero
  mientras siga vigente. Leer un sticker o un QR no demuestra presencia física.
- Recargas y cobros son de prueba; no hay pasarela ni integración bancaria.
- Antes de un uso real harían falta despliegue HTTPS, límites de solicitudes, respaldo,
  gestión de secretos, auditoría y revisión del modelo de acceso físico.

Tecnologías: [Android Compose](https://developer.android.com/compose),
[Kotlin integrado en AGP](https://developer.android.com/build/migrate-to-built-in-kotlin),
[Spring Boot](https://spring.io/projects/spring-boot). Las versiones se fijan en Gradle.
