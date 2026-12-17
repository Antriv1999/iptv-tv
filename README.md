# Futbol - Reproductor IPTV nativo para Android TV / Google TV / Fire TV

Cliente IPTV nativo en Kotlin + **Media3 (ExoPlayer)** optimizado para television (mando D-pad, 4K/1080p por hardware y bajo consumo de RAM).

## Caracteristicas (v1.3.0)

- **Auto-login al arrancar** con soporte para **Xtream Codes** (manual) y URLs **`m3u_plus`**.
- **Favoritos unificados:** guarda canales **LIVE**, **Peliculas** y **Series enteras** (retrocompatible con `favoritos.json` de PC) mostrando el progreso y el ultimo episodio visto.
- **LIVE:** navegacion por categorias, zapping rapido (Arriba/Abajo), conmutador HLS (`.m3u8`) / MPEG-TS (`.ts`) y **EPG ligero bajo demanda** (`get_short_epg`).
- **Peliculas y Series unificadas (A-Z):** sin panel lateral de categorias, rejilla de 6 columnas con posters promocionales (`stream_icon` / `cover`), buscador integrado multi-palabra, filtro rapido de idioma (`Todos / Espanol`) y barra de salto rapido `# A..Z`.
- **Pantalla dedicada de episodios de serie:** selector por temporadas, barra de progreso visual por capitulo y salto automatico al ultimo episodio visto.
- **Reproductor Media3 / ExoPlayer por hardware:** reanudacion directa en el minuto guardado, guardado automatico cada 15s, paso automatico al siguiente episodio, reconexion ante cortes y selector de pistas de audio/subtitulos/zoom (tecla Menu).

## Requisitos de compilacion

- JDK 17, Android SDK (API 35, `build-tools 35.0.0`, `platform-tools`/ADB) y Gradle 8.13.
- Configurar `sdk.dir` en `local.properties` (ignorado en Git) o pasar `-CarpetaHerramientas` a `scripts\compilar.ps1`.

## Uso rapido (PowerShell)

1. Compilar APK y ejecutar tests unitarios (JUnit):
   ```powershell
   .\scripts\compilar.ps1
   ```
2. Instalar en tu Android TV / Google TV / Fire TV via ADB:
   ```powershell
   .\scripts\desplegar_futbol.ps1 -IpDispositivo <IP_TV>
   ```
3. (Opcional) Importar localmente tu `credentials.ini` y `favoritos.json` desde tu cliente de PC:
   ```powershell
   .\scripts\importar_desde_pc.ps1 -IpFireStick <IP_TV> -CarpetaPcIptv <RUTA_CARPETA_PC>
   ```
