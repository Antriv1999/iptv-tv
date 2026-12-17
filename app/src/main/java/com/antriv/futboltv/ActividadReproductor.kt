package com.antriv.futboltv

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.antriv.futboltv.datos.ClienteXtream
import com.antriv.futboltv.datos.RepositorioIptv
import com.antriv.futboltv.dominio.AnalizadorCredenciales
import com.antriv.futboltv.dominio.GestorProgreso
import com.antriv.futboltv.modelo.ProgresoReproduccion
import java.util.Locale

/**
 * Reproductor a pantalla completa sobre Media3 ExoPlayer con aceleracion por hardware,
 * reanudacion directa del minuto guardado, guardado periodico de progreso y salto automatico
 * al siguiente episodio en series.
 */
@OptIn(UnstableApi::class)
class ActividadReproductor : Activity() {

    companion object {
        const val EXTRA_TITULOS: String = "extra_titulos"
        const val EXTRA_URLS: String = "extra_urls"
        const val EXTRA_INDICE_INICIAL: String = "extra_indice_inicial"
        const val EXTRA_ES_LIVE: String = "extra_es_live"
        const val EXTRA_IDS_CONTENIDO: String = "extra_ids_contenido"
        const val EXTRA_TIPO_PROGRESO: String = "extra_tipo_progreso"
        const val EXTRA_ID_SERIE: String = "extra_id_serie"
        const val EXTRA_TEMPORADAS: String = "extra_temporadas"
        const val EXTRA_NUMEROS_EPISODIO: String = "extra_numeros_episodio"
        const val EXTRA_REINICIAR_POSICION: String = "extra_reiniciar_posicion"

        private const val RETRASO_OCULTAR_HUD_MS: Long = 4_000L
        private const val INTERVALO_GUARDADO_PROGRESO_MS: Long = 15_000L
        private const val SALTO_VOD_MS: Long = 15_000L
        private const val MAX_REINTENTOS: Int = 5
        private const val ESPERA_REINTENTO_MS: Long = 1_500L
    }

    private lateinit var repositorio: RepositorioIptv
    private lateinit var vistaReproductor: PlayerView
    private lateinit var cargaReproductor: ProgressBar
    private lateinit var panelHud: View
    private lateinit var textoTitulo: TextView
    private lateinit var textoCalidad: TextView
    private lateinit var textoEstado: TextView
    private lateinit var textoAyuda: TextView

    private var reproductor: ExoPlayer? = null
    private var listaTitulos: ArrayList<String> = arrayListOf()
    private var listaUrls: ArrayList<String> = arrayListOf()
    private var listaIdsContenido: ArrayList<String> = arrayListOf()
    private var tipoProgreso: String = ""
    private var idSerie: String? = null
    private var temporadas: IntArray = intArrayOf()
    private var numerosEpisodio: IntArray = intArrayOf()

    private var indiceActual: Int = 0
    private var esLive: Boolean = true
    private var reiniciarEnInicio: Boolean = false
    private var reintentosActuales: Int = 0
    private var yaProboFormatoAlterno: Boolean = false
    private var modoZoomActivo: Boolean = false
    private var mensajeTemporalHud: String? = null

    private val manejadorUi: Handler = Handler(Looper.getMainLooper())
    private val tareaOcultarHud: Runnable = Runnable {
        mensajeTemporalHud = null
        panelHud.visibility = View.GONE
    }
    private val tareaActualizarTiempo: Runnable = object : Runnable {
        override fun run() {
            actualizarTextoEstado()
            if (panelHud.visibility == View.VISIBLE && !esLive) {
                manejadorUi.postDelayed(this, 1_000L)
            }
        }
    }
    private val tareaGuardadoPeriodico: Runnable = object : Runnable {
        override fun run() {
            guardarProgresoActual(forzarCompletado = false)
            if (!esLive && !isFinishing) {
                manejadorUi.postDelayed(this, INTERVALO_GUARDADO_PROGRESO_MS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.actividad_reproductor)

        repositorio = RepositorioIptv(this)

        listaTitulos = intent.getStringArrayListExtra(EXTRA_TITULOS) ?: arrayListOf()
        listaUrls = intent.getStringArrayListExtra(EXTRA_URLS) ?: arrayListOf()
        listaIdsContenido = intent.getStringArrayListExtra(EXTRA_IDS_CONTENIDO) ?: arrayListOf()
        tipoProgreso = intent.getStringExtra(EXTRA_TIPO_PROGRESO).orEmpty()
        idSerie = intent.getStringExtra(EXTRA_ID_SERIE)
        temporadas = intent.getIntArrayExtra(EXTRA_TEMPORADAS) ?: intArrayOf()
        numerosEpisodio = intent.getIntArrayExtra(EXTRA_NUMEROS_EPISODIO) ?: intArrayOf()

        indiceActual = intent.getIntExtra(EXTRA_INDICE_INICIAL, 0)
            .coerceIn(0, (listaUrls.size - 1).coerceAtLeast(0))
        esLive = intent.getBooleanExtra(EXTRA_ES_LIVE, true)
        reiniciarEnInicio = intent.getBooleanExtra(EXTRA_REINICIAR_POSICION, false)

        if (listaUrls.isEmpty()) {
            finish()
            return
        }

        vincularVistas()
        inicializarReproductor()
        reproducirIndice(indiceActual, ignorarProgresoGuardado = reiniciarEnInicio)
    }

    override fun onPause() {
        super.onPause()
        guardarProgresoActual(forzarCompletado = false)
    }

    override fun onStop() {
        super.onStop()
        reproductor?.pause()
    }

    override fun onDestroy() {
        guardarProgresoActual(forzarCompletado = false)
        manejadorUi.removeCallbacksAndMessages(null)
        reproductor?.release()
        reproductor = null
        super.onDestroy()
    }

    override fun onKeyDown(codigoTecla: Int, evento: KeyEvent?): Boolean {
        val player: ExoPlayer = reproductor ?: return super.onKeyDown(codigoTecla, evento)

        return when (codigoTecla) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (panelHud.visibility != View.VISIBLE) {
                    mostrarHudTemporal()
                } else {
                    if (player.isPlaying) {
                        player.pause()
                        guardarProgresoActual(forzarCompletado = false)
                    } else {
                        player.play()
                    }
                    mostrarHudTemporal()
                }
                true
            }

            KeyEvent.KEYCODE_DPAD_UP -> {
                if (esLive && listaUrls.size > 1) {
                    val siguiente: Int = (indiceActual - 1 + listaUrls.size) % listaUrls.size
                    reproducirIndice(siguiente, ignorarProgresoGuardado = true)
                    true
                } else {
                    mostrarHudTemporal()
                    true
                }
            }

            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (esLive && listaUrls.size > 1) {
                    val siguiente: Int = (indiceActual + 1) % listaUrls.size
                    reproducirIndice(siguiente, ignorarProgresoGuardado = true)
                    true
                } else {
                    mostrarHudTemporal()
                    true
                }
            }

            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                if (!esLive) {
                    val destino: Long = (player.currentPosition - SALTO_VOD_MS).coerceAtLeast(0L)
                    player.seekTo(destino)
                    mostrarHudTemporal()
                    true
                } else {
                    mostrarHudTemporal()
                    true
                }
            }

            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                if (!esLive) {
                    val duracion: Long = player.duration.coerceAtLeast(0L)
                    val destino: Long = if (duracion > 0L) {
                        (player.currentPosition + SALTO_VOD_MS).coerceAtMost(duracion)
                    } else {
                        player.currentPosition + SALTO_VOD_MS
                    }
                    player.seekTo(destino)
                    mostrarHudTemporal()
                    true
                } else {
                    mostrarHudTemporal()
                    true
                }
            }

            KeyEvent.KEYCODE_MENU -> {
                mostrarMenuReproductor()
                true
            }

            KeyEvent.KEYCODE_BACK -> {
                guardarProgresoActual(forzarCompletado = false)
                finish()
                true
            }

            else -> super.onKeyDown(codigoTecla, evento)
        }
    }

    private fun vincularVistas() {
        vistaReproductor = findViewById(R.id.vista_reproductor)
        cargaReproductor = findViewById(R.id.carga_reproductor)
        panelHud = findViewById(R.id.panel_hud_reproductor)
        textoTitulo = findViewById(R.id.texto_titulo_reproduccion)
        textoCalidad = findViewById(R.id.texto_calidad_reproduccion)
        textoEstado = findViewById(R.id.texto_estado_reproduccion)
        textoAyuda = findViewById(R.id.texto_ayuda_mando)

        textoAyuda.text = if (esLive) {
            "Arriba/Abajo: cambiar canal · OK: pausa/info · Menu: audio, formato HLS/TS y zoom · Atras: salir"
        } else {
            "Izq/Der: -/+15s · OK: pausa/info · Menu: reiniciar, episodios, audio y subtitulos · Atras: salir"
        }
    }

    private fun inicializarReproductor() {
        val fabricaHttp = DefaultHttpDataSource.Factory()
            .setUserAgent(ClienteXtream.USER_AGENT_REPRODUCTOR)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)

        val controlCarga = DefaultLoadControl.Builder()
            .setBufferDurationsMs(4_000, 15_000, 1_500, 3_000)
            .build()

        val exo: ExoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(fabricaHttp))
            .setLoadControl(controlCarga)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(estado: Int) {
                when (estado) {
                    Player.STATE_BUFFERING -> {
                        cargaReproductor.visibility = View.VISIBLE
                    }
                    Player.STATE_READY -> {
                        cargaReproductor.visibility = View.GONE
                        reintentosActuales = 0
                        actualizarTextoEstado()
                        if (!esLive) {
                            manejadorUi.removeCallbacks(tareaGuardadoPeriodico)
                            manejadorUi.postDelayed(tareaGuardadoPeriodico, INTERVALO_GUARDADO_PROGRESO_MS)
                        }
                    }
                    Player.STATE_ENDED -> {
                        cargaReproductor.visibility = View.GONE
                        if (esLive) {
                            programarReconexion("Stream finalizado, reconectando...")
                        } else {
                            guardarProgresoActual(forzarCompletado = true)
                            if (indiceActual < listaUrls.lastIndex) {
                                mensajeTemporalHud = "Siguiente episodio: ${listaTitulos.getOrElse(indiceActual + 1) { "" }}"
                                reproducirIndice(indiceActual + 1, ignorarProgresoGuardado = false)
                            } else {
                                mostrarHudTemporal()
                            }
                        }
                    }
                    Player.STATE_IDLE -> Unit
                }
            }

            override fun onVideoSizeChanged(tamano: VideoSize) {
                if (tamano.width > 0 && tamano.height > 0) {
                    val fps: Float = exo.videoFormat?.frameRate ?: 0f
                    val textoFps: String = if (fps > 1f) " · ${fps.toInt()} fps" else ""
                    textoCalidad.text = "${tamano.width}x${tamano.height}$textoFps"
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                cargaReproductor.visibility = View.VISIBLE
                if (esLive && !yaProboFormatoAlterno) {
                    yaProboFormatoAlterno = true
                    val urlActual: String = listaUrls[indiceActual]
                    val usarHlsAhora: Boolean = !urlActual.endsWith(".m3u8")
                    val urlAlterna: String = AnalizadorCredenciales.aplicarFormatoLive(urlActual, usarHlsAhora)
                    if (urlAlterna != urlActual) {
                        listaUrls[indiceActual] = urlAlterna
                        mensajeTemporalHud = "Cambiando formato de stream automaticamente..."
                        mostrarHudTemporal()
                        cargarUrlEnPlayer(urlAlterna, posicionInicialMs = 0L)
                        return
                    }
                }
                programarReconexion("Corte de red, reconectando...")
            }
        })

        reproductor = exo
        vistaReproductor.player = exo
    }

    private fun reproducirIndice(nuevoIndice: Int, ignorarProgresoGuardado: Boolean) {
        indiceActual = nuevoIndice
        reintentosActuales = 0
        yaProboFormatoAlterno = false

        var posicionReanudacionMs = 0L
        if (!esLive && !ignorarProgresoGuardado && tipoProgreso.isNotEmpty()) {
            val idActual: String? = listaIdsContenido.getOrNull(indiceActual)
            if (!idActual.isNullOrBlank()) {
                val guardado: ProgresoReproduccion? =
                    GestorProgreso.obtenerProgreso(repositorio.cargarProgreso(), tipoProgreso, idActual)
                if (guardado != null && guardado.esReanudable()) {
                    posicionReanudacionMs = guardado.posicionMs
                    mensajeTemporalHud = "Reanudando en ${GestorProgreso.formatearTiempo(posicionReanudacionMs)}"
                }
            }
        }

        textoTitulo.text = listaTitulos.getOrElse(indiceActual) { "Reproduciendo" }
        textoCalidad.text = ""
        cargaReproductor.visibility = View.VISIBLE
        mostrarHudTemporal()

        cargarUrlEnPlayer(listaUrls[indiceActual], posicionInicialMs = posicionReanudacionMs)
    }

    private fun cargarUrlEnPlayer(url: String, posicionInicialMs: Long) {
        val player: ExoPlayer = reproductor ?: return
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        if (posicionInicialMs > 0L) {
            player.seekTo(posicionInicialMs)
        }
        player.playWhenReady = true
    }

    private fun guardarProgresoActual(forzarCompletado: Boolean) {
        if (esLive || tipoProgreso.isEmpty()) return
        val idActual: String = listaIdsContenido.getOrNull(indiceActual)?.takeIf { it.isNotBlank() } ?: return
        val player: ExoPlayer = reproductor ?: return

        val duracion: Long = player.duration.takeIf { it > 0L } ?: 0L
        val posicion: Long = if (forzarCompletado && duracion > 0L) {
            duracion
        } else {
            player.currentPosition.coerceAtLeast(0L)
        }

        if (!forzarCompletado && posicion < 3_000L) return

        val registro = ProgresoReproduccion(
            tipo = tipoProgreso,
            idContenido = idActual,
            idSerie = idSerie,
            temporada = temporadas.getOrElse(indiceActual) { 0 },
            numeroEpisodio = numerosEpisodio.getOrElse(indiceActual) { 0 },
            posicionMs = if (forzarCompletado && duracion == 0L) 100L else posicion,
            duracionMs = if (forzarCompletado && duracion == 0L) 100L else duracion,
            actualizadoEnMs = System.currentTimeMillis()
        )
        repositorio.registrarProgreso(registro)
    }

    private fun programarReconexion(mensaje: String) {
        if (reintentosActuales >= MAX_REINTENTOS) {
            cargaReproductor.visibility = View.GONE
            mensajeTemporalHud = "No se pudo conectar al servidor tras $MAX_REINTENTOS intentos."
            mostrarHudTemporal()
            return
        }
        reintentosActuales++
        mensajeTemporalHud = "$mensaje ($reintentosActuales/$MAX_REINTENTOS)"
        mostrarHudTemporal()

        manejadorUi.postDelayed({
            if (!isFinishing && reproductor != null) {
                val posActual: Long = if (esLive) 0L else (reproductor?.currentPosition ?: 0L)
                cargarUrlEnPlayer(listaUrls[indiceActual], posicionInicialMs = posActual)
            }
        }, ESPERA_REINTENTO_MS)
    }

    private fun mostrarHudTemporal() {
        panelHud.visibility = View.VISIBLE
        actualizarTextoEstado()
        manejadorUi.removeCallbacks(tareaOcultarHud)
        manejadorUi.postDelayed(tareaOcultarHud, RETRASO_OCULTAR_HUD_MS)
        manejadorUi.removeCallbacks(tareaActualizarTiempo)
        if (!esLive) {
            manejadorUi.postDelayed(tareaActualizarTiempo, 1_000L)
        }
    }

    private fun actualizarTextoEstado() {
        val aviso: String? = mensajeTemporalHud
        if (!aviso.isNullOrBlank()) {
            textoEstado.text = aviso
            return
        }
        val player: ExoPlayer = reproductor ?: return
        if (esLive) {
            val formato: String = if (listaUrls[indiceActual].endsWith(".m3u8")) "HLS" else "MPEG-TS"
            val estado: String = if (player.isPlaying) "EN DIRECTO" else "PAUSADO"
            textoEstado.text = "$estado · $formato · Canal ${indiceActual + 1}/${listaUrls.size}"
        } else {
            val actual: String = GestorProgreso.formatearTiempo(player.currentPosition)
            val total: String = GestorProgreso.formatearTiempo(player.duration.coerceAtLeast(0L))
            val estado: String = if (player.isPlaying) "Reproduciendo" else "En pausa"
            textoEstado.text = "$estado · $actual / $total"
        }
    }

    private fun mostrarMenuReproductor() {
        val etiquetas: MutableList<String> = mutableListOf()
        val acciones: MutableList<() -> Unit> = mutableListOf()

        if (!esLive) {
            etiquetas.add("Empezar desde el principio (00:00)")
            acciones.add {
                mensajeTemporalHud = "Reiniciando desde 00:00"
                reproductor?.seekTo(0L)
                reproductor?.play()
                mostrarHudTemporal()
            }
            if (indiceActual < listaUrls.lastIndex) {
                etiquetas.add("Siguiente episodio")
                acciones.add {
                    guardarProgresoActual(forzarCompletado = false)
                    reproducirIndice(indiceActual + 1, ignorarProgresoGuardado = false)
                }
            }
            if (indiceActual > 0) {
                etiquetas.add("Episodio anterior")
                acciones.add {
                    guardarProgresoActual(forzarCompletado = false)
                    reproducirIndice(indiceActual - 1, ignorarProgresoGuardado = false)
                }
            }
        }

        etiquetas.add("Cambiar pista de audio")
        acciones.add { mostrarSelectorPistas(C.TRACK_TYPE_AUDIO, "Pista de audio") }

        etiquetas.add("Cambiar subtitulos")
        acciones.add { mostrarSelectorPistas(C.TRACK_TYPE_TEXT, "Subtitulos") }

        etiquetas.add(if (modoZoomActivo) "Pantalla: Ajustar (sin recorte)" else "Pantalla: Zoom completo")
        acciones.add {
            modoZoomActivo = !modoZoomActivo
            vistaReproductor.resizeMode = if (modoZoomActivo) {
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            } else {
                AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
            mostrarHudTemporal()
        }

        if (esLive) {
            val esHlsActual: Boolean = listaUrls[indiceActual].endsWith(".m3u8")
            etiquetas.add(if (esHlsActual) "Cambiar formato a MPEG-TS (.ts)" else "Cambiar formato a HLS (.m3u8)")
            acciones.add {
                val actual: String = listaUrls[indiceActual]
                val nueva: String = AnalizadorCredenciales.aplicarFormatoLive(actual, usarHls = !esHlsActual)
                listaUrls[indiceActual] = nueva
                reintentosActuales = 0
                cargarUrlEnPlayer(nueva, posicionInicialMs = 0L)
                mostrarHudTemporal()
            }
        }

        AlertDialog.Builder(this, R.style.TemaDialogoOscuro)
            .setTitle("Opciones de reproduccion")
            .setItems(etiquetas.toTypedArray()) { _, indice ->
                acciones.getOrNull(indice)?.invoke()
            }
            .show()
    }

    private fun mostrarSelectorPistas(tipoPista: Int, tituloDialogo: String) {
        val player: ExoPlayer = reproductor ?: return
        val etiquetas: MutableList<String> = mutableListOf()
        val acciones: MutableList<() -> Unit> = mutableListOf()

        if (tipoPista == C.TRACK_TYPE_TEXT) {
            etiquetas.add("Desactivar subtitulos")
            acciones.add {
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
        }

        val grupos = player.currentTracks.groups
        for (grupo in grupos) {
            if (grupo.type != tipoPista) continue
            for (i in 0 until grupo.length) {
                val formato = grupo.getTrackFormat(i)
                val idioma: String = formato.language ?: "Desconocido"
                val etiqueta: String = formato.label?.takeIf { it.isNotBlank() } ?: idioma.uppercase(Locale.ROOT)
                val marca: String = if (grupo.isTrackSelected(i)) " (Activa)" else ""
                etiquetas.add("$etiqueta$marca")
                acciones.add {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(tipoPista, false)
                        .setOverrideForType(TrackSelectionOverride(grupo.mediaTrackGroup, i))
                        .build()
                }
            }
        }

        if (etiquetas.isEmpty()) {
            mensajeTemporalHud = "No hay pistas alternativas disponibles"
            mostrarHudTemporal()
            return
        }

        AlertDialog.Builder(this, R.style.TemaDialogoOscuro)
            .setTitle(tituloDialogo)
            .setItems(etiquetas.toTypedArray()) { _, indice ->
                acciones.getOrNull(indice)?.invoke()
                mostrarHudTemporal()
            }
            .show()
    }
}
