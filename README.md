# UTEZ Student Wallet & Access Control

Credencial estudiantil, monedero de cafetería y control de acceso en una sola app.
El alumno consulta su saldo, compra con un QR temporal y entra con biometría; Control Escolar
administra alumnos, catálogo y terminales; los stickers NFC simulan torniquetes y cajas. El dinero es ficticio.

- **App móvil:** Android nativo, Kotlin y Jetpack Compose.
- **Servidor:** API REST en Spring Boot (Kotlin).
- **Base de datos:** PostgreSQL en Docker.
- **Sensores:** NFC, cámara (QR y fotografía) y biometría.

## Integrantes

| Matrícula | Nombre |
| --- | --- |
| _Pendiente_ | _Pendiente_ |

## Probar la aplicación

## Probar la aplicación

1. Abre **esta carpeta** en Android Studio y sincroniza Gradle.
2. Usa JDK 25 para Gradle e instala Android SDK 36 y Build Tools 36.0.0 si el IDE lo solicita.
3. Ejecuta el módulo `app` en un emulador o teléfono con Android 8.0 o posterior.
4. Mantén activado **Demo en este dispositivo**. Pulsa Alumno o Administrador para
   completar las credenciales y después Iniciar sesión.

| Cuenta | Usuario | Contraseña de prueba |
| --- | --- | --- |
| Alumno activo | `20240001` | `Alumno123!` |
| Administrador | `admin` | `Admin123!` |
| Alumno inactivo | `20240002` | `Alumno123!` |

El alumno inicial tiene $185.00 MXN ficticios. Las cuentas creadas por administrador
empiezan con saldo cero y deben cambiar su contraseña temporal. Los cambios sobreviven
al cierre de la app; borrar sus datos restablece la demo. Las contraseñas anteriores
dejan de funcionar si las cambias. Son cuentas exclusivas de demostración.

## Funciones implementadas

- Inicio de sesión y navegación según rol; cambio de contraseña inicial obligatorio.
- Credencial y monedero seleccionables, saldo y estatus del alumno.
- Directorio con búsqueda, filtros por carrera/estatus, alta, edición, inactivación y baja lógica.
- Recargas simuladas con una tarjeta ficticia predefinida; no solicita datos bancarios reales.
- Catálogo, carrito, revisión del importe, QR temporal y autoterminal para probar con un solo celular.
- QR de acceso firmado y temporal, con validación de un uso en terminal administrativa.
- Historial de compras, recargas y accesos; acceso y pago acercando el celular a stickers NFC.
- Fotografía mediante la aplicación de cámara del dispositivo (miniatura JPEG para el prototipo).
- Modo Servidor con URL configurable. Los errores de red nunca cambian una compra a modo local.

## Probar la versión 0.2

- **Biometría en tu teléfono:** registra una huella en los ajustes de Android. Entra con
  contraseña, abre **Perfil → Activar biometría** y acepta el diálogo de Android. Pulsa
  **Bloquear y probar biometría** y luego **Entrar con biometría**. Funciona en Demo,
  sin internet ni servidor. Si el teléfono no admite biometría fuerte, usa la contraseña.
  **Cerrar sesión y olvidar acceso** elimina el permiso guardado para esa cuenta.
- **QR con cámara:** inicia el servidor local y conecta los dos teléfonos a la misma API.
  En uno, el alumno genera un QR de acceso o compra. En el otro, el administrador abre
  **Terminal → Escanear QR con cámara**. La app muestra la finalidad, el alumno y el
  total si es un cobro. Confirma para usar el QR. El pegado manual sigue disponible.
- **Administración:** en **Alumnos**, abre **Historial y cambios** para ver movimientos,
  estatus y autor de los cambios. **Restablecer clave** asigna una contraseña temporal y
  revoca las sesiones y los accesos biométricos anteriores del alumno.
- **Cafetería:** el administrador gestiona nombre, precio y disponibilidad en **Catálogo**.
  El alumno ve los artículos agotados y puede consultar o compartir comprobantes desde
  **Historial**. Los cambios de precio no alteran comprobantes anteriores.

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

En la app desactiva **Demo en este dispositivo** y usa `http://127.0.0.1:8080`.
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
acerca el sticker de cada terminal.

**Torniquete:** el alumno abre **Inicio → Entrar acercando al torniquete** y acerca su celular.
Aparece **Pase** y se registra la entrada, o **Acceso denegado** si está inactivo.

**Cafetería:** el alumno pide en el mostrador. El administrador abre
**Terminales → Cobrar en esta caja**, elige productos y pulsa **Enviar cobro**. El alumno
selecciona su tarjeta de monedero, pulsa **Pagar acercando a la caja**, acerca el celular,
revisa el total y confirma con su huella (o con el botón si no tiene biometría disponible).
La caja muestra quién pagó. El cobro vence en 5 minutos.

La caja necesita otro dispositivo conectado al mismo servidor, por ejemplo un emulador en la
laptop. Con un solo celular también se puede en modo Demo, cambiando de cuenta.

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
  pulsa **Entrar** o **Pagar en caja con NFC o QR** y luego **Escanear el QR de la terminal**.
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

Los modos Demo y Servidor tienen **datos independientes**. Dos demos en distintos
teléfonos no pueden validar los códigos entre sí. El servidor puede funcionar sin
internet externo si teléfonos y computadora comparten una red local.

## Recorridos para la exposición

**Alumno:** iniciar sesión → seleccionar monedero → recargar → cafetería → agregar productos
→ preparar compra → revisar importe → autorizar QR → pagar en autoterminal → revisar historial.

**Control escolar:** entrar como administrador → registrar alumno → iniciar sesión con su
matrícula → cambiar contraseña temporal → volver a administrador → inactivar → comprobar
que no se permiten recargas, compras ni accesos.

**QR con dos dispositivos:** ambos en modo Servidor → alumno crea QR → copia el contenido
o lo comparte al portapapeles del dispositivo de pruebas → administrador lo pega en Terminal.
La vigencia es de 45 segundos. También puedes usar el botón Escanear QR con cámara en Terminal.
En un mismo celular puedes copiar el QR de acceso, cerrar el diálogo, cerrar sesión y
entrar como administrador antes de que venza. La autoterminal evita ese cambio para las compras.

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
- El modo teléfono a teléfono por NFC (HCE) está escrito pero no está conectado a la app.
- Un rol de cafetería separado del administrador, si el equipo lo necesita.
- La demo local funciona sin internet. El modo Servidor **no implementa acceso offline
  provisional** ni sincronización de eventos: sin servidor disponible, no autoriza operaciones.
- Expirar y consumir QR reduce la reutilización; una captura podría ser usada primero
  mientras siga vigente. La simulación de acceso no demuestra presencia física.
- Recargas y cobros son de prueba; no hay pasarela ni integración bancaria.
- Antes de un uso real harían falta despliegue HTTPS, límites de solicitudes, respaldo,
  gestión de secretos, auditoría y revisión del modelo de acceso físico.

Tecnologías: [Android Compose](https://developer.android.com/compose),
[Kotlin integrado en AGP](https://developer.android.com/build/migrate-to-built-in-kotlin),
[Spring Boot](https://spring.io/projects/spring-boot). Las versiones se fijan en Gradle.
