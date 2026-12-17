param(
    [Parameter(Mandatory = $true)]
    [string]$IpFireStick,
    [string]$CarpetaPcIptv = "",
    [string]$RutaAdb = ""
)

$ErrorActionPreference = "Stop"

$raiz = Split-Path -Parent $PSScriptRoot
$carpetaProyectos = Split-Path -Parent $raiz

if ([string]::IsNullOrWhiteSpace($CarpetaPcIptv)) {
    $CarpetaPcIptv = Join-Path $carpetaProyectos "iptv-player\IPTV"
}
if ([string]::IsNullOrWhiteSpace($RutaAdb)) {
    $RutaAdb = Join-Path $carpetaProyectos "firestick-tvos-launcher\.tools\android-sdk\platform-tools\adb.exe"
}

$carpetaDestino = "/sdcard/Android/data/com.antriv.futboltv/files"

if (-not (Test-Path $RutaAdb)) {
    throw "No se encontro adb.exe en $RutaAdb"
}

& $RutaAdb connect "${IpFireStick}:5555" | Out-Null
$destino = @("-s", "${IpFireStick}:5555")

& $RutaAdb @destino shell mkdir -p $carpetaDestino

$ficheroCreds = Join-Path $CarpetaPcIptv "credentials.ini"
if (Test-Path $ficheroCreds) {
    Write-Output "Enviando sesion al dispositivo (se borrara automaticamente tras importar)..."
    & $RutaAdb @destino push $ficheroCreds "$carpetaDestino/import_sesion.ini" | Out-Null
} else {
    Write-Output "Aviso: no se encontro credentials.ini en $CarpetaPcIptv"
}

$ficheroFavs = Join-Path $CarpetaPcIptv "favoritos.json"
if (Test-Path $ficheroFavs) {
    Write-Output "Enviando favoritos.json al dispositivo..."
    & $RutaAdb @destino push $ficheroFavs "$carpetaDestino/import_favoritos.json" | Out-Null
} else {
    Write-Output "Aviso: no se encontro favoritos.json en $CarpetaPcIptv"
}

Write-Output "Reiniciando Futbol para importar automaticamente..."
& $RutaAdb @destino shell am force-stop com.antriv.futboltv
& $RutaAdb @destino shell am start -n "com.antriv.futboltv/.ActividadPrincipal"
Write-Output "Importacion lanzada. Verifica en la TV."
