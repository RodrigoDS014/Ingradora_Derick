# UTEZ Wallet · Antes de presentar

Carpeta del proyecto: `C:\Users\rodri\dev\escuela\Integradora_Derick`

## 1. Un día antes

- [ ] Matrículas y nombres en el `README.md`.
- [ ] Avisar al equipo del código retirado (`docs/CAMBIOS_PRELIMINARES.md`).
- [ ] Commit, unir a `main`, subir a GitHub y comprobar la liga desde una ventana privada (o dar acceso al docente).
- [ ] Pegar la liga en Classroom antes de la sesión.
- [ ] Probar todo **sin el internet de casa**, tal como estará en la escuela. No actualizar ni borrar
      Docker, Gradle o Android Studio después de esa prueba.
- [ ] App actualizada en el celular (sección 7).

## 2. Qué llevar

- [ ] Laptop con cargador.
- [ ] Celular cargado, con NFC y huella registrada.
- [ ] Los 2 stickers marcados: **Entrada** y **Caja**.
- [ ] Cable USB (respaldo).

## 3. Levantar el servidor (por Wi-Fi)

1. Activar en Windows **Configuración → Red e Internet → Zona con cobertura inalámbrica móvil**.
2. Conectar el celular a esa red. Si avisa que no hay internet, elegir seguir conectado.
3. Abrir **Docker Desktop** y esperar a que termine de iniciar.
4. En PowerShell:

```powershell
cd C:\Users\rodri\dev\escuela\Integradora_Derick; powershell -ExecutionPolicy Bypass -File .\iniciar-wifi.ps1
```

5. **No cerrar esa ventana.** El servidor está listo cuando aparece `Started ApplicationKt`
   (la barra de Gradle se queda "ejecutando"; es normal). Se detiene con `Ctrl+C`.
6. Panel en la laptop: `http://localhost:8080` en **Chrome o Edge**.

Solo la primera vez en una computadora (PowerShell **como administrador**):

```powershell
New-NetFirewallRule -DisplayName "UTEZ Wallet 8080" -Direction Inbound -Protocol TCP -LocalPort 8080 -RemoteAddress LocalSubnet -Action Allow
```

## 4. Conectar la app

1. En el inicio, tocar la **tuerca** (arriba a la derecha).
2. Elegir **Zona Wi-Fi** (`http://192.168.137.1:8080`) o escribir la dirección que muestre el script.
3. Confirmar que **Usar sin servidor** esté apagado.
4. **Probar conexión** → debe decir "El servidor responde" → **Guardar**.
5. La **llave** (abajo a la izquierda) rellena las cuentas. Usuarios y contraseñas: tabla del `README.md`.
6. Si cambió la dirección, entrar con contraseña y activar otra vez la biometría en **Perfil**.

## 5. Plan B: cable USB

Con **Depuración USB** activa y el cable conectado:

```powershell
cd C:\Users\rodri\dev\escuela\Integradora_Derick; docker compose up -d --wait; .\gradlew.bat -PbackendOnly :server:bootRun
```

En otra ventana:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8080 tcp:8080
```

En la tuerca elegir **USB**. Si se desconecta el cable, repetir el comando `adb reverse`.

## 6. Ensayo y guion (15 minutos)

Comprobar antes: el alumno está **Activo**, tiene saldo y no ha cambiado su contraseña.

1. **Problema:** credencial, accesos y pagos de cafetería en una sola app.
2. **Alumno:** iniciar sesión, mostrar credencial y saldo, activar biometría y entrar con huella.
3. **NFC:** entrada en el torniquete ("Pase" en el celular y en el panel).
4. **Autoservicio:** armar carrito → **Pagar en caja con NFC o QR** → huella → comprobante.
5. **Mostrador:** enviar un cobro desde el panel y pagarlo con el celular.
6. **Cámara:** escanear el QR fijo de una terminal (respaldo sin NFC).
7. **Administrador (CRUD):** crear, consultar, editar y dar de baja un alumno o producto.
8. **Regla de negocio:** inactivar al alumno → "Acceso denegado" → **volver a activarlo**.
9. Cerrar: API en Spring Boot, datos en PostgreSQL, límites del proyecto.

Tiempos: el QR del alumno dura **45 segundos**; un cobro de caja, **5 minutos**.

## 7. Instalar la app actualizada

Con el cable conectado y depuración USB:

```powershell
cd C:\Users\rodri\dev\escuela\Integradora_Derick; .\gradlew.bat :app:installDebug
```

## 8. Si algo falla

| Problema | Qué hacer |
| --- | --- |
| La app no conecta | Abrir `http://192.168.137.1:8080/health` en el celular. Revisar red, datos móviles apagados y regla del firewall |
| Error con Docker | Abrir Docker Desktop, esperar y repetir el script |
| "Otro servidor ya usa esta base de datos" o puerto ocupado | Cerrar la otra ventana del servidor con `Ctrl+C` |
| La sesión se cerró | Normal al reiniciar el servidor: iniciar sesión otra vez |
| El NFC no lee | Encender NFC, mantener la app abierta y quitar fundas gruesas; usar el QR del panel |
| Sticker no reconocido | Entrar como administrador → **Terminales → Grabar sticker** |
| La cámara del panel no abre | Usar `http://localhost:8080` en Chrome o Edge y permitir la cámara |
| El panel se ve viejo | Recargar con `F5` |
| No hay biometría | Entrar con contraseña |

**Cuidado:** `docker compose down -v` borra todos los datos, incluidos stickers y QR registrados.
