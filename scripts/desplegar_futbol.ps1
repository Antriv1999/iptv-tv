param(
    [string]$IpDispositivo = "",
    [string]$IpFireStick = "",
    [string]$RutaAdb = ""
)

$ErrorActionPreference = "Stop"

$raiz = Split-Path -Parent $PSScriptRoot
$ipObjetivo = if (-not [string]::IsNullOrWhiteSpace($IpDispositivo)) { $IpDispositivo } else { $IpFireStick }

if ([string]::IsNullOrWhiteSpace($RutaAdb)) {
    $RutaAdb = Join-Path (Split-Path -Parent $raiz) "firestick-tvos-launcher\.tools\android-sdk\platform-tools\adb.exe"
}
$apk = Join-Path $raiz "app\build\outputs\apk\release\app-release.apk"

if (-not (Test-Path $RutaAdb)) {
    throw "No se encontro adb.exe en $RutaAdb"
}
if (-not (Test-Path $apk)) {
    throw "No se encontro el APK compilado en $apk. Ejecuta scripts\compilar.ps1 primero."
}

if ($ipObjetivo -ne "") {
    & $RutaAdb connect "${ipObjetivo}:5555"
}

$destino = if ($ipObjetivo -ne "") { @("-s", "${ipObjetivo}:5555") } else { @() }

Write-Output "Instalando Futbol en el dispositivo..."
& $RutaAdb @destino install -r $apk
if ($LASTEXITCODE -ne 0) {
    throw "Error instalando Futbol via ADB"
}

Write-Output "Abriendo Futbol..."
& $RutaAdb @destino shell am start -n "com.antriv.futboltv/.ActividadPrincipal"
Write-Output "Despliegue completado."
