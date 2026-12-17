param(
    [switch]$SoloTests,
    [string]$CarpetaHerramientas = ""
)

$ErrorActionPreference = "Stop"

$raiz = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($CarpetaHerramientas)) {
    $CarpetaHerramientas = Join-Path (Split-Path -Parent $raiz) "firestick-tvos-launcher\.tools"
}

$env:JAVA_HOME = Join-Path $CarpetaHerramientas "jdk"
$env:ANDROID_HOME = Join-Path $CarpetaHerramientas "android-sdk"
$env:ANDROID_SDK_ROOT = Join-Path $CarpetaHerramientas "android-sdk"
$env:GRADLE_USER_HOME = Join-Path $CarpetaHerramientas "gradle-home"

$gradleBat = Join-Path $CarpetaHerramientas "gradle\bin\gradle.bat"

Push-Location $raiz
try {
    if ($SoloTests) {
        & $gradleBat testDebugUnitTest --no-daemon
    } else {
        & $gradleBat testDebugUnitTest assembleRelease --no-daemon
    }
    if ($LASTEXITCODE -ne 0) {
        throw "Error en Gradle (codigo $LASTEXITCODE)"
    }

    if (-not $SoloTests) {
        $apk = Join-Path $raiz "app\build\outputs\apk\release\app-release.apk"
        if (Test-Path $apk) {
            $tamanoKb = [math]::Round((Get-Item $apk).Length / 1KB, 1)
            Write-Output "APK Futbol compilado: $apk ($tamanoKb KB)"
        }
    }
} finally {
    Pop-Location
}
