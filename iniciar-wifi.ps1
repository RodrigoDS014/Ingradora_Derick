# Inicia el servidor para que el celular se conecte por la zona Wi-Fi de la laptop.
# Antes: abre Docker Desktop y activa la "Zona con cobertura inalambrica movil" de Windows.
# Uso:  powershell -ExecutionPolicy Bypass -File .\iniciar-wifi.ps1
# Usalo solo en una red propia: la conexion viaja sin cifrar y las cuentas de prueba son publicas.
Set-Location $PSScriptRoot

docker compose up -d --wait
if ($LASTEXITCODE -ne 0) { Write-Host "No se pudo iniciar la base de datos. Revisa que Docker Desktop este abierto." -ForegroundColor Red; exit 1 }

Write-Host ""
Write-Host "En la app (Demo desactivado) usa una de estas direcciones:" -ForegroundColor Green
Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.IPAddress -ne "127.0.0.1" -and $_.IPAddress -notlike "169.254.*" -and $_.InterfaceAlias -notlike "vEthernet*" } |
    ForEach-Object {
        $nota = if ($_.IPAddress -eq "192.168.137.1") { "  <- zona Wi-Fi de la laptop" } else { "" }
        Write-Host ("  http://{0}:8080   ({1}){2}" -f $_.IPAddress, $_.InterfaceAlias, $nota)
    }
Write-Host "El panel en esta laptop sigue en http://localhost:8080"
Write-Host "Para detener el servidor: Ctrl+C"
Write-Host ""

$env:WALLET_HOST = "0.0.0.0"
.\gradlew.bat -PbackendOnly :server:bootRun
