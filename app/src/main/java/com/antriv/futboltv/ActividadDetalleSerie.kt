package com.antriv.futboltv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.antriv.futboltv.datos.ClienteXtream
import com.antriv.futboltv.datos.RepositorioIptv
import com.antriv.futboltv.dominio.AnalizadorCredenciales
import com.antriv.futboltv.dominio.GestorFavoritos
import com.antriv.futboltv.dominio.GestorProgreso
import com.antriv.futboltv.modelo.CanalFavorito
import com.antriv.futboltv.modelo.CredencialesXtream
import com.antriv.futboltv.modelo.EpisodioSerie
import com.antriv.futboltv.modelo.ProgresoReproduccion
import com.antriv.futboltv.modelo.TipoContenido
import com.antriv.futboltv.ui.AdaptadorEpisodiosSerie
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Pantalla dedicada de temporadas y episodios de una serie.
 * Al abrirse, selecciona automaticamente la temporada y enfoca el ultimo episodio visto,
 * mostrando una barra de progreso visual en cada capitulo visto o en curso.
 */
class ActividadDetalleSerie : Activity() {

    companion object {
        const val EXTRA_ID_SERIE: String = "extra_id_serie"
        const val EXTRA_NOMBRE_SERIE: String = "extra_nombre_serie"
    }

    private val alcanceUi: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val clienteXtream: ClienteXtream = ClienteXtream()
    private lateinit var repositorio: RepositorioIptv

    private lateinit var textoNombreSerie: TextView
    private lateinit var textoResumenUltimo: TextView
    private lateinit var botonFavoritoSerie: Button
    private lateinit var listaTemporadas: RecyclerView
    private lateinit var listaEpisodios: RecyclerView
    private lateinit var textoSinEpisodios: TextView
    private lateinit var cargaEpisodios: ProgressBar

    private lateinit var adaptadorTemporadas: AdaptadorTemporadas
    private lateinit var adaptadorEpisodios: AdaptadorEpisodiosSerie

    private var idSerie: String = ""
    private var nombreSerie: String = ""
    private var credenciales: CredencialesXtream? = null
    private var todosEpisodios: List<EpisodioSerie> = emptyList()
    private var temporadasDisponibles: List<Int> = emptyList()
    private var temporadaSeleccionada: Int = 1
    private var progresosActuales: Map<String, ProgresoReproduccion> = emptyMap()
    private var favoritosActuales: List<CanalFavorito> = emptyList()
    private var primeraCargaCompletada: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.actividad_detalle_serie)

        idSerie = intent.getStringExtra(EXTRA_ID_SERIE).orEmpty().trim()
        nombreSerie = intent.getStringExtra(EXTRA_NOMBRE_SERIE).orEmpty().trim()
        if (idSerie.isEmpty()) {
            finish()
            return
        }

        repositorio = RepositorioIptv(this)
        credenciales = repositorio.cargarCredenciales()
        favoritosActuales = repositorio.cargarFavoritos()
        progresosActuales = repositorio.cargarProgreso()

        vincularVistas()
        configurarListas()
        actualizarBotonFavorito()
        cargarEpisodios()
    }

    override fun onResume() {
        super.onResume()
        favoritosActuales = repositorio.cargarFavoritos()
        progresosActuales = repositorio.cargarProgreso()
        actualizarBotonFavorito()
        if (primeraCargaCompletada && todosEpisodios.isNotEmpty()) {
            posicionarEnUltimoEpisodioVisto()
        }
    }

    override fun onDestroy() {
        alcanceUi.cancel()
        super.onDestroy()
    }

    private fun vincularVistas() {
        textoNombreSerie = findViewById(R.id.texto_nombre_serie)
        textoResumenUltimo = findViewById(R.id.texto_resumen_ultimo_visto)
        botonFavoritoSerie = findViewById(R.id.boton_favorito_serie)
        listaTemporadas = findViewById(R.id.lista_temporadas)
        listaEpisodios = findViewById(R.id.lista_episodios)
        textoSinEpisodios = findViewById(R.id.texto_sin_episodios)
        cargaEpisodios = findViewById(R.id.carga_episodios)

        textoNombreSerie.text = nombreSerie
        botonFavoritoSerie.setOnClickListener { alternarFavoritoSerie() }
    }

    private fun configurarListas() {
        adaptadorTemporadas = AdaptadorTemporadas { temporada ->
            seleccionarTemporada(temporada, enfocarEpisodioId = null)
        }
        listaTemporadas.apply {
            layoutManager = LinearLayoutManager(this@ActividadDetalleSerie, LinearLayoutManager.HORIZONTAL, false)
            adapter = adaptadorTemporadas
            itemAnimator = null
        }

        adaptadorEpisodios = AdaptadorEpisodiosSerie(
            alPulsar = { episodio -> reproducirEpisodio(episodio, reiniciar = false) },
            alAbrirOpciones = { episodio -> mostrarOpcionesEpisodio(episodio) }
        )
        listaEpisodios.apply {
            layoutManager = LinearLayoutManager(this@ActividadDetalleSerie)
            adapter = adaptadorEpisodios
            itemAnimator = null
        }
    }

    private fun cargarEpisodios() {
        val creds: CredencialesXtream = credenciales ?: run {
            cargaEpisodios.visibility = View.GONE
            textoSinEpisodios.visibility = View.VISIBLE
            return
        }

        cargaEpisodios.visibility = View.VISIBLE
        textoSinEpisodios.visibility = View.GONE

        alcanceUi.launch {
            val descargados: List<EpisodioSerie> = clienteXtream.obtenerEpisodiosSerie(creds, idSerie)
            cargaEpisodios.visibility = View.GONE
            primeraCargaCompletada = true

            if (descargados.isEmpty()) {
                textoSinEpisodios.visibility = View.VISIBLE
                return@launch
            }

            todosEpisodios = descargados
            temporadasDisponibles = descargados.map { it.temporada }.distinct().sorted()
            posicionarEnUltimoEpisodioVisto()
        }
    }

    private fun posicionarEnUltimoEpisodioVisto() {
        val ultimo: ProgresoReproduccion? =
            GestorProgreso.obtenerUltimoEpisodioDeSerie(progresosActuales, idSerie)

        if (ultimo != null) {
            val estado: String = GestorProgreso.formatearEstadoCorto(ultimo)
            textoResumenUltimo.text = "Ultimo visto: T${ultimo.temporada}E${ultimo.numeroEpisodio} · $estado"
        } else {
            textoResumenUltimo.text = "${temporadasDisponibles.size} temporadas · ${todosEpisodios.size} episodios"
        }

        val temporadaObjetivo: Int = if (ultimo != null && ultimo.temporada in temporadasDisponibles) {
            ultimo.temporada
        } else {
            temporadasDisponibles.firstOrNull() ?: 1
        }
        seleccionarTemporada(temporadaObjetivo, enfocarEpisodioId = ultimo?.idContenido)
    }

    private fun seleccionarTemporada(temporada: Int, enfocarEpisodioId: String?) {
        temporadaSeleccionada = temporada
        adaptadorTemporadas.actualizar(temporadasDisponibles, temporada)

        val episodiosTemporada: List<EpisodioSerie> = todosEpisodios.filter { it.temporada == temporada }
        val ultimo: ProgresoReproduccion? =
            GestorProgreso.obtenerUltimoEpisodioDeSerie(progresosActuales, idSerie)

        adaptadorEpisodios.actualizar(episodiosTemporada, progresosActuales, ultimo?.idContenido)

        val indiceObjetivo: Int = if (enfocarEpisodioId != null) {
            episodiosTemporada.indexOfFirst { it.id == enfocarEpisodioId }.coerceAtLeast(0)
        } else {
            0
        }

        if (episodiosTemporada.isNotEmpty()) {
            val layoutMgr = listaEpisodios.layoutManager as? LinearLayoutManager
            layoutMgr?.scrollToPositionWithOffset(indiceObjetivo, 80)
            listaEpisodios.post {
                listaEpisodios.layoutManager?.findViewByPosition(indiceObjetivo)?.requestFocus()
            }
        }
    }

    private fun reproducirEpisodio(episodio: EpisodioSerie, reiniciar: Boolean) {
        val creds: CredencialesXtream = credenciales ?: return
        val indiceGlobal: Int = todosEpisodios.indexOfFirst { it.id == episodio.id }.coerceAtLeast(0)

        val titulos = ArrayList(todosEpisodios.map { "$nombreSerie · T${it.temporada}E${it.numero}" })
        val urls = ArrayList(
            todosEpisodios.map { ep ->
                AnalizadorCredenciales.construirUrlStream(
                    creds,
                    TipoContenido.SERIE,
                    ep.id,
                    ep.extension,
                    usarHls = false
                )
            }
        )
        val ids = ArrayList(todosEpisodios.map { it.id })
        val temporadas = todosEpisodios.map { it.temporada }.toIntArray()
        val numeros = todosEpisodios.map { it.numero }.toIntArray()

        val intent = Intent(this, ActividadReproductor::class.java).apply {
            putStringArrayListExtra(ActividadReproductor.EXTRA_TITULOS, titulos)
            putStringArrayListExtra(ActividadReproductor.EXTRA_URLS, urls)
            putExtra(ActividadReproductor.EXTRA_INDICE_INICIAL, indiceGlobal)
            putExtra(ActividadReproductor.EXTRA_ES_LIVE, false)
            putStringArrayListExtra(ActividadReproductor.EXTRA_IDS_CONTENIDO, ids)
            putExtra(ActividadReproductor.EXTRA_TIPO_PROGRESO, "episode")
            putExtra(ActividadReproductor.EXTRA_ID_SERIE, idSerie)
            putExtra(ActividadReproductor.EXTRA_TEMPORADAS, temporadas)
            putExtra(ActividadReproductor.EXTRA_NUMEROS_EPISODIO, numeros)
            putExtra(ActividadReproductor.EXTRA_REINICIAR_POSICION, reiniciar)
        }
        startActivity(intent)
    }

    private fun mostrarOpcionesEpisodio(episodio: EpisodioSerie) {
        val opciones: Array<String> = arrayOf(
            "Reproducir desde el principio (00:00)",
            "Marcar como visto",
            "Marcar como no visto"
        )
        AlertDialog.Builder(this, R.style.TemaDialogoOscuro)
            .setTitle("T${episodio.temporada}E${episodio.numero} · ${episodio.titulo}")
            .setItems(opciones) { _, indice ->
                when (indice) {
                    0 -> reproducirEpisodio(episodio, reiniciar = true)
                    1 -> {
                        val visto = ProgresoReproduccion(
                            tipo = "episode",
                            idContenido = episodio.id,
                            idSerie = idSerie,
                            temporada = episodio.temporada,
                            numeroEpisodio = episodio.numero,
                            posicionMs = 100L,
                            duracionMs = 100L,
                            actualizadoEnMs = System.currentTimeMillis()
                        )
                        repositorio.registrarProgreso(visto)
                        progresosActuales = repositorio.cargarProgreso()
                        posicionarEnUltimoEpisodioVisto()
                    }
                    2 -> {
                        repositorio.eliminarProgreso("episode", episodio.id)
                        progresosActuales = repositorio.cargarProgreso()
                        posicionarEnUltimoEpisodioVisto()
                    }
                }
            }
            .show()
    }

    private fun alternarFavoritoSerie() {
        val yaEsFav: Boolean = GestorFavoritos.esFavorito(favoritosActuales, "series", idSerie)
        favoritosActuales = if (yaEsFav) {
            GestorFavoritos.eliminar(favoritosActuales, "series", idSerie)
        } else {
            GestorFavoritos.agregar(
                favoritosActuales,
                CanalFavorito(streamId = idSerie, nombre = nombreSerie, tipoStream = "series", extension = "")
            )
        }
        repositorio.guardarFavoritos(favoritosActuales)
        actualizarBotonFavorito()
        Toast.makeText(
            this,
            if (yaEsFav) "Serie quitada de Favoritos" else "Serie guardada en Favoritos",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun actualizarBotonFavorito() {
        val esFav: Boolean = GestorFavoritos.esFavorito(favoritosActuales, "series", idSerie)
        botonFavoritoSerie.text = if (esFav) "En Favoritos" else "Anadir a Favoritos"
        botonFavoritoSerie.isSelected = esFav
    }

    private class AdaptadorTemporadas(
        private val alSeleccionar: (Int) -> Unit
    ) : RecyclerView.Adapter<AdaptadorTemporadas.ContenedorTemp>() {

        private var temporadas: List<Int> = emptyList()
        private var seleccionada: Int = 1

        fun actualizar(nuevas: List<Int>, activa: Int) {
            temporadas = nuevas
            seleccionada = activa
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(padre: ViewGroup, tipoVista: Int): ContenedorTemp {
            val boton = Button(padre.context).apply {
                setBackgroundResource(R.drawable.selector_pestana)
                setTextColor(padre.context.getColor(R.color.texto_principal))
                textSize = 13f
                isAllCaps = false
                setPadding(28, 0, 28, 0)
                layoutParams = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    (36 * padre.resources.displayMetrics.density).toInt()
                ).apply {
                    marginEnd = (8 * padre.resources.displayMetrics.density).toInt()
                }
            }
            return ContenedorTemp(boton)
        }

        override fun onBindViewHolder(holder: ContenedorTemp, posicion: Int) {
            val num: Int = temporadas[posicion]
            holder.boton.text = "Temporada $num"
            holder.boton.isSelected = (num == seleccionada)
            holder.boton.setOnClickListener { alSeleccionar(num) }
        }

        override fun getItemCount(): Int = temporadas.size

        class ContenedorTemp(val boton: Button) : RecyclerView.ViewHolder(boton)
    }
}
