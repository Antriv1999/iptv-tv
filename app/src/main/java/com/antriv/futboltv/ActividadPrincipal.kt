package com.antriv.futboltv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.antriv.futboltv.datos.CargadorPosters
import com.antriv.futboltv.datos.ClienteXtream
import com.antriv.futboltv.datos.RepositorioIptv
import com.antriv.futboltv.dominio.AnalizadorCredenciales
import com.antriv.futboltv.dominio.FiltradorCatalogo
import com.antriv.futboltv.dominio.GestorFavoritos
import com.antriv.futboltv.dominio.GestorProgreso
import com.antriv.futboltv.modelo.CanalFavorito
import com.antriv.futboltv.modelo.CategoriaIptv
import com.antriv.futboltv.modelo.CredencialesXtream
import com.antriv.futboltv.modelo.ElementoCatalogo
import com.antriv.futboltv.modelo.InfoCuentaXtream
import com.antriv.futboltv.modelo.ProgresoReproduccion
import com.antriv.futboltv.modelo.TipoContenido
import com.antriv.futboltv.ui.AdaptadorFilasTv
import com.antriv.futboltv.ui.AdaptadorPostersCatalogo
import com.antriv.futboltv.ui.FilaListaTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pantalla principal de Futbol (cliente IPTV nativo para Google TV / Android TV):
 * auto-login, Favoritos (LIVE, Peliculas y Series con barra de progreso), LIVE (categorias + EPG),
 * Peliculas y Series (rejilla A-Z de posters con buscador, filtro de idioma y salto A-Z) y Ajustes.
 */
class ActividadPrincipal : Activity() {

    private enum class Pestana {
        FAVORITOS,
        LIVE,
        PELICULAS,
        SERIES,
        AJUSTES
    }

    companion object {
        private const val COLUMNAS_POSTERS: Int = 6
        private const val DEBOUNCE_BUSQUEDA_MS: Long = 250L
    }

    private val alcanceUi: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val clienteXtream: ClienteXtream = ClienteXtream()
    private lateinit var repositorio: RepositorioIptv
    private lateinit var cargadorPosters: CargadorPosters

    private lateinit var tabFavoritos: Button
    private lateinit var tabLive: Button
    private lateinit var tabPeliculas: Button
    private lateinit var tabSeries: Button
    private lateinit var tabAjustes: Button
    private lateinit var botonBuscar: Button

    private lateinit var textoEstadoGeneral: TextView
    private lateinit var textoEpgActual: TextView

    // Vista Favoritos / LIVE
    private lateinit var contenedorCatalogo: View
    private lateinit var panelCategorias: View
    private lateinit var listaCategorias: RecyclerView
    private lateinit var listaElementos: RecyclerView
    private lateinit var textoListaVacia: TextView
    private lateinit var indicadorCarga: ProgressBar

    // Vista Peliculas / Series unificada
    private lateinit var contenedorPosters: View
    private lateinit var entradaBusquedaPosters: EditText
    private lateinit var botonLimpiarBusqueda: Button
    private lateinit var botonFiltroIdioma: Button
    private lateinit var textoContadorPosters: TextView
    private lateinit var barraLetrasAz: RecyclerView
    private lateinit var rejillaPosters: RecyclerView
    private lateinit var textoPostersVacio: TextView
    private lateinit var indicadorCargaPosters: ProgressBar

    // Vista Ajustes
    private lateinit var contenedorAjustes: View
    private lateinit var textoInfoCuenta: TextView
    private lateinit var botonFormatoHls: Button
    private lateinit var botonImportarAdb: Button
    private lateinit var botonRecargarCatalogo: Button
    private lateinit var botonCerrarSesion: Button
    private lateinit var entradaM3uPlus: EditText
    private lateinit var botonConectarM3u: Button
    private lateinit var entradaServidor: EditText
    private lateinit var entradaUsuario: EditText
    private lateinit var entradaContrasena: EditText
    private lateinit var botonConectarManual: Button

    private lateinit var adaptadorCategorias: AdaptadorFilasTv
    private lateinit var adaptadorElementos: AdaptadorFilasTv
    private lateinit var adaptadorPosters: AdaptadorPostersCatalogo
    private lateinit var adaptadorLetrasAz: AdaptadorLetrasAz

    private var pestanaActual: Pestana = Pestana.FAVORITOS
    private var credencialesActivas: CredencialesXtream? = null
    private var infoCuentaActiva: InfoCuentaXtream? = null
    private var usarHls: Boolean = true
    private var soloEspanolActivo: Boolean = false
    private var favoritos: List<CanalFavorito> = emptyList()
    private var progresos: Map<String, ProgresoReproduccion> = emptyMap()

    private val cacheCategoriasLive: MutableList<CategoriaIptv> = mutableListOf()
    private var categoriasLiveCargadas: Boolean = false
    private val cacheCanalesLivePorCategoria: MutableMap<String, List<ElementoCatalogo>> = mutableMapOf()
    private val cacheCatalogoUnificado: MutableMap<TipoContenido, List<ElementoCatalogo>> = mutableMapOf()

    private var categoriaLiveSeleccionadaId: String? = null
    private var elementosLiveVisibles: List<ElementoCatalogo> = emptyList()
    private var favoritosVisibles: List<CanalFavorito> = emptyList()
    private var postersVisiblesActuales: List<ElementoCatalogo> = emptyList()
    private var filtroBusquedaLista: String = ""
    private var ignorarEventoTextoBuscador: Boolean = false

    private var trabajoCarga: Job? = null
    private var trabajoBusquedaPosters: Job? = null
    private var trabajoEpg: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.actividad_principal)

        repositorio = RepositorioIptv(this)
        cargadorPosters = CargadorPosters(this)
        usarHls = repositorio.obtenerUsarHls()

        vincularVistas()
        configurarPestanas()
        configurarListas()
        configurarVistaPosters()
        configurarAjustes()

        val (credImportadas, favsImportados) = repositorio.importarArchivosPendientesSiExisten()
        favoritos = repositorio.cargarFavoritos()
        progresos = repositorio.cargarProgreso()
        if (credImportadas || favsImportados) {
            Toast.makeText(this, "Datos importados desde PC", Toast.LENGTH_SHORT).show()
        }

        val guardadas: CredencialesXtream? = repositorio.cargarCredenciales()
        if (guardadas != null) {
            rellenarCamposAjustes(guardadas)
            iniciarSesion(guardadas, guardarAlExito = false, abrirAlTerminar = true)
        } else {
            actualizarTextoCuenta()
            cambiarPestana(Pestana.AJUSTES)
            textoEstadoGeneral.setText(R.string.estado_sin_sesion)
        }
    }

    override fun onResume() {
        super.onResume()
        favoritos = repositorio.cargarFavoritos()
        progresos = repositorio.cargarProgreso()
        when (pestanaActual) {
            Pestana.FAVORITOS -> renderizarFavoritos(enfocarPrimero = false)
            Pestana.PELICULAS, Pestana.SERIES -> adaptadorPosters.actualizar(postersVisiblesActuales)
            else -> Unit
        }
    }

    override fun onDestroy() {
        alcanceUi.cancel()
        super.onDestroy()
    }

    override fun onTrimMemory(nivel: Int) {
        super.onTrimMemory(nivel)
        if (nivel >= TRIM_MEMORY_UI_HIDDEN) {
            cargadorPosters.limpiarMemoria()
        }
    }

    private fun vincularVistas() {
        tabFavoritos = findViewById(R.id.tab_favoritos)
        tabLive = findViewById(R.id.tab_live)
        tabPeliculas = findViewById(R.id.tab_peliculas)
        tabSeries = findViewById(R.id.tab_series)
        tabAjustes = findViewById(R.id.tab_ajustes)
        botonBuscar = findViewById(R.id.boton_buscar)

        textoEstadoGeneral = findViewById(R.id.texto_estado_general)
        textoEpgActual = findViewById(R.id.texto_epg_actual)

        contenedorCatalogo = findViewById(R.id.contenedor_catalogo)
        panelCategorias = findViewById(R.id.panel_categorias)
        listaCategorias = findViewById(R.id.lista_categorias)
        listaElementos = findViewById(R.id.lista_elementos)
        textoListaVacia = findViewById(R.id.texto_lista_vacia)
        indicadorCarga = findViewById(R.id.indicador_carga)

        contenedorPosters = findViewById(R.id.contenedor_posters)
        entradaBusquedaPosters = findViewById(R.id.entrada_busqueda_posters)
        botonLimpiarBusqueda = findViewById(R.id.boton_limpiar_busqueda)
        botonFiltroIdioma = findViewById(R.id.boton_filtro_idioma)
        textoContadorPosters = findViewById(R.id.texto_contador_posters)
        barraLetrasAz = findViewById(R.id.barra_letras_az)
        rejillaPosters = findViewById(R.id.rejilla_posters)
        textoPostersVacio = findViewById(R.id.texto_posters_vacio)
        indicadorCargaPosters = findViewById(R.id.indicador_carga_posters)

        contenedorAjustes = findViewById(R.id.contenedor_ajustes)
        textoInfoCuenta = findViewById(R.id.texto_info_cuenta)
        botonFormatoHls = findViewById(R.id.boton_formato_hls)
        botonImportarAdb = findViewById(R.id.boton_importar_adb)
        botonRecargarCatalogo = findViewById(R.id.boton_recargar_catalogo)
        botonCerrarSesion = findViewById(R.id.boton_cerrar_sesion)
        entradaM3uPlus = findViewById(R.id.entrada_m3u_plus)
        botonConectarM3u = findViewById(R.id.boton_conectar_m3u)
        entradaServidor = findViewById(R.id.entrada_servidor)
        entradaUsuario = findViewById(R.id.entrada_usuario)
        entradaContrasena = findViewById(R.id.entrada_contrasena)
        botonConectarManual = findViewById(R.id.boton_conectar_manual)
    }

    private fun configurarPestanas() {
        tabFavoritos.setOnClickListener { cambiarPestana(Pestana.FAVORITOS) }
        tabLive.setOnClickListener { cambiarPestana(Pestana.LIVE) }
        tabPeliculas.setOnClickListener { cambiarPestana(Pestana.PELICULAS) }
        tabSeries.setOnClickListener { cambiarPestana(Pestana.SERIES) }
        tabAjustes.setOnClickListener { cambiarPestana(Pestana.AJUSTES) }
        botonBuscar.setOnClickListener {
            if (pestanaActual == Pestana.PELICULAS || pestanaActual == Pestana.SERIES) {
                entradaBusquedaPosters.requestFocus()
                val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(entradaBusquedaPosters, InputMethodManager.SHOW_IMPLICIT)
            } else {
                mostrarDialogoBusquedaLista()
            }
        }
    }

    private fun configurarListas() {
        adaptadorCategorias = AdaptadorFilasTv(
            alPulsar = { _, fila -> seleccionarCategoriaLive(fila.id) }
        )

        adaptadorElementos = AdaptadorFilasTv(
            alPulsar = { posicion, _ -> manejarPulsacionLista(posicion) },
            alEnfocar = { posicion, _ -> solicitarEpgBajoDemandaSiAplica(posicion) },
            alPulsarOpciones = { posicion, _ -> manejarMenuFavoritoLista(posicion) }
        )

        listaCategorias.apply {
            layoutManager = LinearLayoutManager(this@ActividadPrincipal)
            adapter = adaptadorCategorias
            itemAnimator = null
        }

        listaElementos.apply {
            layoutManager = LinearLayoutManager(this@ActividadPrincipal)
            adapter = adaptadorElementos
            itemAnimator = null
        }
    }

    private fun configurarVistaPosters() {
        adaptadorPosters = AdaptadorPostersCatalogo(
            cargadorPosters = cargadorPosters,
            alcanceUi = alcanceUi,
            esFavoritoFn = { el ->
                val tipoFav: String = if (el.tipo == TipoContenido.PELICULA) "movie" else "series"
                GestorFavoritos.esFavorito(favoritos, tipoFav, el.id)
            },
            porcentajeProgresoFn = { el ->
                obtenerPorcentajeProgresoElemento(el)
            },
            alPulsar = { elemento -> manejarPulsacionPoster(elemento) },
            alPulsarOpciones = { elemento -> manejarMenuFavoritoPoster(elemento) }
        )

        rejillaPosters.apply {
            layoutManager = GridLayoutManager(this@ActividadPrincipal, COLUMNAS_POSTERS)
            adapter = adaptadorPosters
            itemAnimator = null
            setHasFixedSize(false)
            setItemViewCacheSize(18)
        }

        adaptadorLetrasAz = AdaptadorLetrasAz(FiltradorCatalogo.LETRAS_INDICE_AZ) { letra ->
            saltarALetraEnRejilla(letra)
        }
        barraLetrasAz.apply {
            layoutManager = LinearLayoutManager(this@ActividadPrincipal, LinearLayoutManager.HORIZONTAL, false)
            adapter = adaptadorLetrasAz
            itemAnimator = null
        }

        entradaBusquedaPosters.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (ignorarEventoTextoBuscador) return
                val tipo: TipoContenido = tipoParaPestana(pestanaActual) ?: return
                if (tipo != TipoContenido.PELICULA && tipo != TipoContenido.SERIE) return
                programarFiltradoPosters(tipo, s?.toString().orEmpty())
            }
        })

        botonLimpiarBusqueda.setOnClickListener {
            entradaBusquedaPosters.setText("")
            rejillaPosters.post { rejillaPosters.layoutManager?.findViewByPosition(0)?.requestFocus() }
        }

        actualizarTextoBotonIdioma()
        botonFiltroIdioma.setOnClickListener {
            soloEspanolActivo = !soloEspanolActivo
            actualizarTextoBotonIdioma()
            val tipo: TipoContenido = tipoParaPestana(pestanaActual) ?: return@setOnClickListener
            if (tipo == TipoContenido.PELICULA || tipo == TipoContenido.SERIE) {
                programarFiltradoPosters(tipo, entradaBusquedaPosters.text.toString(), inmediato = true)
            }
        }
    }

    private fun configurarAjustes() {
        actualizarTextoBotonHls()

        botonFormatoHls.setOnClickListener {
            usarHls = !usarHls
            repositorio.guardarUsarHls(usarHls)
            actualizarTextoBotonHls()
            Toast.makeText(
                this,
                if (usarHls) "Formato LIVE cambiado a HLS (.m3u8)" else "Formato LIVE cambiado a MPEG-TS (.ts)",
                Toast.LENGTH_SHORT
            ).show()
        }

        botonImportarAdb.setOnClickListener {
            val (credOk, favsOk) = repositorio.importarArchivosPendientesSiExisten()
            favoritos = repositorio.cargarFavoritos()
            if (credOk) {
                val nuevas: CredencialesXtream? = repositorio.cargarCredenciales()
                if (nuevas != null) {
                    rellenarCamposAjustes(nuevas)
                    iniciarSesion(nuevas, guardarAlExito = false, abrirAlTerminar = true)
                    return@setOnClickListener
                }
            }
            if (favsOk) {
                Toast.makeText(this, "Favoritos importados (${favoritos.size})", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    this,
                    "No hay archivos pendientes. Ejecuta scripts\\importar_desde_pc.ps1 en tu PC",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        botonRecargarCatalogo.setOnClickListener {
            limpiarCachesCatalogo()
            val activas: CredencialesXtream? = credencialesActivas
            if (activas != null) {
                iniciarSesion(activas, guardarAlExito = false, abrirAlTerminar = true)
            }
        }

        botonCerrarSesion.setOnClickListener {
            repositorio.borrarCredenciales()
            credencialesActivas = null
            infoCuentaActiva = null
            limpiarCachesCatalogo()
            actualizarTextoCuenta()
            textoEstadoGeneral.setText(R.string.estado_sin_sesion)
            Toast.makeText(this, "Sesion cerrada", Toast.LENGTH_SHORT).show()
        }

        botonConectarM3u.setOnClickListener {
            val url: String = entradaM3uPlus.text.toString().trim()
            val extraidas: CredencialesXtream? = AnalizadorCredenciales.extraerDesdeUrlM3uPlus(url)
            if (extraidas == null) {
                Toast.makeText(this, "URL m3u_plus no valida", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            rellenarCamposAjustes(extraidas)
            iniciarSesion(extraidas, guardarAlExito = true, abrirAlTerminar = true)
        }

        botonConectarManual.setOnClickListener {
            val servidor: String = AnalizadorCredenciales.normalizarServidor(entradaServidor.text.toString())
            val usuario: String = entradaUsuario.text.toString().trim()
            val contrasena: String = entradaContrasena.text.toString().trim()
            if (servidor.isEmpty() || usuario.isEmpty() || contrasena.isEmpty()) {
                Toast.makeText(this, "Completa servidor, usuario y contrasena", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            iniciarSesion(
                CredencialesXtream(servidor, usuario, contrasena),
                guardarAlExito = true,
                abrirAlTerminar = true
            )
        }
    }

    private fun iniciarSesion(
        credenciales: CredencialesXtream,
        guardarAlExito: Boolean,
        abrirAlTerminar: Boolean
    ) {
        textoEstadoGeneral.setText(R.string.estado_conectando)
        indicadorCarga.visibility = View.VISIBLE

        trabajoCarga?.cancel()
        trabajoCarga = alcanceUi.launch {
            val info: InfoCuentaXtream? = clienteXtream.verificarLogin(credenciales)
            indicadorCarga.visibility = View.GONE

            if (info == null) {
                textoEstadoGeneral.setText(R.string.estado_error_login)
                Toast.makeText(this@ActividadPrincipal, R.string.estado_error_login, Toast.LENGTH_LONG).show()
                cambiarPestana(Pestana.AJUSTES)
                return@launch
            }

            credencialesActivas = credenciales
            infoCuentaActiva = info
            if (guardarAlExito) {
                repositorio.guardarCredenciales(credenciales)
            }
            limpiarCachesCatalogo()
            actualizarTextoCuenta()

            if (abrirAlTerminar) {
                val destino: Pestana = if (favoritos.isNotEmpty()) Pestana.FAVORITOS else Pestana.LIVE
                cambiarPestana(destino)
            }
        }
    }

    private fun cambiarPestana(nuevaPestana: Pestana) {
        pestanaActual = nuevaPestana
        filtroBusquedaLista = ""
        textoEpgActual.text = ""
        trabajoEpg?.cancel()
        trabajoBusquedaPosters?.cancel()

        tabFavoritos.isSelected = (nuevaPestana == Pestana.FAVORITOS)
        tabLive.isSelected = (nuevaPestana == Pestana.LIVE)
        tabPeliculas.isSelected = (nuevaPestana == Pestana.PELICULAS)
        tabSeries.isSelected = (nuevaPestana == Pestana.SERIES)
        tabAjustes.isSelected = (nuevaPestana == Pestana.AJUSTES)

        contenedorCatalogo.visibility = View.GONE
        contenedorPosters.visibility = View.GONE
        contenedorAjustes.visibility = View.GONE

        when (nuevaPestana) {
            Pestana.AJUSTES -> {
                contenedorAjustes.visibility = View.VISIBLE
                botonBuscar.visibility = View.GONE
                textoEstadoGeneral.text = "Configuracion de cuenta y reproduccion"
            }
            Pestana.FAVORITOS -> {
                contenedorCatalogo.visibility = View.VISIBLE
                panelCategorias.visibility = View.GONE
                botonBuscar.visibility = View.VISIBLE
                textoEstadoGeneral.setText(R.string.pista_favoritos)
                renderizarFavoritos(enfocarPrimero = true)
            }
            Pestana.LIVE -> {
                contenedorCatalogo.visibility = View.VISIBLE
                panelCategorias.visibility = View.VISIBLE
                botonBuscar.visibility = View.VISIBLE
                textoEstadoGeneral.setText(R.string.pista_catalogo)
                cargarCategoriasLive()
            }
            Pestana.PELICULAS -> {
                contenedorPosters.visibility = View.VISIBLE
                botonBuscar.visibility = View.GONE
                entradaBusquedaPosters.hint = "Buscar pelicula por nombre..."
                textoEstadoGeneral.text = "Peliculas (A-Z) · OK para ver · Manten OK o Menu para Favoritos"
                reiniciarTextoBuscadorPosters()
                cargarCatalogoUnificado(TipoContenido.PELICULA)
            }
            Pestana.SERIES -> {
                contenedorPosters.visibility = View.VISIBLE
                botonBuscar.visibility = View.GONE
                entradaBusquedaPosters.hint = "Buscar serie por nombre..."
                textoEstadoGeneral.text = "Series (A-Z) · OK para episodios · Manten OK o Menu para Favoritos"
                reiniciarTextoBuscadorPosters()
                cargarCatalogoUnificado(TipoContenido.SERIE)
            }
        }
    }

    private fun reiniciarTextoBuscadorPosters() {
        ignorarEventoTextoBuscador = true
        entradaBusquedaPosters.setText("")
        ignorarEventoTextoBuscador = false
    }

    private fun cargarCatalogoUnificado(tipo: TipoContenido) {
        val creds: CredencialesXtream = credencialesActivas ?: run {
            textoPostersVacio.setText(R.string.estado_sin_sesion)
            textoPostersVacio.visibility = View.VISIBLE
            textoContadorPosters.text = ""
            adaptadorPosters.actualizar(emptyList())
            return
        }

        val cacheado: List<ElementoCatalogo>? = cacheCatalogoUnificado[tipo]
        if (cacheado != null) {
            programarFiltradoPosters(tipo, entradaBusquedaPosters.text.toString(), inmediato = true)
            return
        }

        textoPostersVacio.visibility = View.GONE
        indicadorCargaPosters.visibility = View.VISIBLE
        textoContadorPosters.text = "Cargando catalogo..."
        adaptadorPosters.actualizar(emptyList())

        trabajoCarga?.cancel()
        trabajoCarga = alcanceUi.launch {
            val descargados: List<ElementoCatalogo> = clienteXtream.obtenerElementos(creds, tipo, idCategoria = null)
            val ordenados: List<ElementoCatalogo> = withContext(Dispatchers.Default) {
                FiltradorCatalogo.ordenarAlfabeticamente(descargados)
            }
            indicadorCargaPosters.visibility = View.GONE
            cacheCatalogoUnificado[tipo] = ordenados

            if (tipoParaPestana(pestanaActual) == tipo) {
                programarFiltradoPosters(tipo, entradaBusquedaPosters.text.toString(), inmediato = true)
            }
        }
    }

    private fun programarFiltradoPosters(
        tipo: TipoContenido,
        consulta: String,
        inmediato: Boolean = false
    ) {
        trabajoBusquedaPosters?.cancel()
        val catalogoCompleto: List<ElementoCatalogo> = cacheCatalogoUnificado[tipo] ?: return

        trabajoBusquedaPosters = alcanceUi.launch {
            if (!inmediato) {
                delay(DEBOUNCE_BUSQUEDA_MS)
            }
            val filtrados: List<ElementoCatalogo> = withContext(Dispatchers.Default) {
                val baseIdioma: List<ElementoCatalogo> = if (soloEspanolActivo) {
                    FiltradorCatalogo.filtrarSoloEspanol(catalogoCompleto)
                } else {
                    catalogoCompleto
                }
                FiltradorCatalogo.filtrarPorTexto(baseIdioma, consulta)
            }
            if (tipoParaPestana(pestanaActual) == tipo) {
                mostrarPostersEnRejilla(filtrados, tipo, consulta)
            }
        }
    }

    private fun mostrarPostersEnRejilla(
        elementos: List<ElementoCatalogo>,
        tipo: TipoContenido,
        consulta: String
    ) {
        postersVisiblesActuales = elementos
        adaptadorPosters.actualizar(elementos)
        rejillaPosters.scrollToPosition(0)

        val etiquetaTipo: String = if (tipo == TipoContenido.PELICULA) "peliculas" else "series"
        textoContadorPosters.text = if (consulta.isBlank()) {
            "${elementos.size} $etiquetaTipo"
        } else {
            "${elementos.size} resultados"
        }

        if (elementos.isEmpty()) {
            textoPostersVacio.text = if (consulta.isBlank()) {
                "No se encontraron $etiquetaTipo"
            } else {
                "Sin resultados para \"$consulta\""
            }
            textoPostersVacio.visibility = View.VISIBLE
        } else {
            textoPostersVacio.visibility = View.GONE
        }
    }

    private fun saltarALetraEnRejilla(letra: String) {
        val indice: Int = FiltradorCatalogo.obtenerIndiceParaLetra(postersVisiblesActuales, letra)
        if (indice < 0) {
            Toast.makeText(this, "Sin titulos con la letra $letra", Toast.LENGTH_SHORT).show()
            return
        }
        val layoutMgr = rejillaPosters.layoutManager as? GridLayoutManager
        layoutMgr?.scrollToPositionWithOffset(indice, 10)
        rejillaPosters.post {
            rejillaPosters.layoutManager?.findViewByPosition(indice)?.requestFocus()
        }
    }

    private fun obtenerPorcentajeProgresoElemento(elemento: ElementoCatalogo): Int {
        return when (elemento.tipo) {
            TipoContenido.PELICULA -> {
                val prog: ProgresoReproduccion? = GestorProgreso.obtenerProgreso(progresos, "movie", elemento.id)
                if (prog == null) 0 else if (prog.estaCompletado()) 100 else prog.porcentaje()
            }
            TipoContenido.SERIE -> {
                val ultimo: ProgresoReproduccion? = GestorProgreso.obtenerUltimoEpisodioDeSerie(progresos, elemento.id)
                if (ultimo == null) 0 else if (ultimo.estaCompletado()) 100 else ultimo.porcentaje()
            }
            TipoContenido.LIVE -> 0
        }
    }

    private fun manejarPulsacionPoster(elemento: ElementoCatalogo) {
        val creds: CredencialesXtream = credencialesActivas ?: return
        when (elemento.tipo) {
            TipoContenido.PELICULA -> {
                lanzarPelicula(creds, elemento.id, elemento.nombre, elemento.extension, reiniciar = false)
            }
            TipoContenido.SERIE -> {
                abrirDetalleSerie(elemento.id, elemento.nombre)
            }
            TipoContenido.LIVE -> Unit
        }
    }

    private fun manejarMenuFavoritoPoster(elemento: ElementoCatalogo) {
        val candidato: CanalFavorito = GestorFavoritos.crearDesdeElemento(elemento)
        val yaEsFav: Boolean = GestorFavoritos.esFavorito(favoritos, candidato.tipoStream, candidato.streamId)
        val opciones: MutableList<String> = mutableListOf(
            if (yaEsFav) "Quitar de Favoritos" else "Anadir a Favoritos"
        )
        val acciones: MutableList<() -> Unit> = mutableListOf({
            favoritos = if (yaEsFav) {
                GestorFavoritos.eliminar(favoritos, candidato.tipoStream, candidato.streamId)
            } else {
                GestorFavoritos.agregar(favoritos, candidato)
            }
            repositorio.guardarFavoritos(favoritos)
            adaptadorPosters.actualizar(postersVisiblesActuales)
            Toast.makeText(
                this,
                if (yaEsFav) "Quitado de Favoritos" else "Guardado en Favoritos",
                Toast.LENGTH_SHORT
            ).show()
        })

        if (elemento.tipo == TipoContenido.PELICULA) {
            val prog: ProgresoReproduccion? = GestorProgreso.obtenerProgreso(progresos, "movie", elemento.id)
            if (prog != null) {
                opciones.add("Reproducir desde el principio (00:00)")
                acciones.add {
                    val creds: CredencialesXtream = credencialesActivas ?: return@add
                    lanzarPelicula(creds, elemento.id, elemento.nombre, elemento.extension, reiniciar = true)
                }
                opciones.add("Borrar progreso guardado")
                acciones.add {
                    repositorio.eliminarProgreso("movie", elemento.id)
                    progresos = repositorio.cargarProgreso()
                    adaptadorPosters.actualizar(postersVisiblesActuales)
                }
            }
        }

        AlertDialog.Builder(this, R.style.TemaDialogoOscuro)
            .setTitle(elemento.nombre)
            .setItems(opciones.toTypedArray()) { _, indice ->
                acciones.getOrNull(indice)?.invoke()
            }
            .show()
    }

    private fun renderizarFavoritos(enfocarPrimero: Boolean) {
        favoritosVisibles = GestorFavoritos.filtrar(favoritos, filtroBusquedaLista)
        val filas: List<FilaListaTv> = favoritosVisibles.map { fav ->
            when (fav.tipoStream) {
                "live" -> FilaListaTv(
                    id = "live:${fav.streamId}",
                    titulo = fav.nombre,
                    etiqueta = "LIVE"
                )
                "movie" -> {
                    val prog: ProgresoReproduccion? = GestorProgreso.obtenerProgreso(progresos, "movie", fav.streamId)
                    val sufijo: String = if (prog != null) " · ${GestorProgreso.formatearEstadoCorto(prog)}" else ""
                    val pct: Int = if (prog == null) 0 else if (prog.estaCompletado()) 100 else prog.porcentaje()
                    FilaListaTv(
                        id = "movie:${fav.streamId}",
                        titulo = fav.nombre,
                        etiqueta = "PELI$sufijo",
                        porcentajeProgreso = pct
                    )
                }
                "series" -> {
                    val ultimo: ProgresoReproduccion? =
                        GestorProgreso.obtenerUltimoEpisodioDeSerie(progresos, fav.streamId)
                    val etiqueta: String = if (ultimo != null) {
                        val estado: String = GestorProgreso.formatearEstadoCorto(ultimo)
                        "SERIE · T${ultimo.temporada}E${ultimo.numeroEpisodio} · $estado"
                    } else {
                        "SERIE"
                    }
                    val pct: Int = if (ultimo == null) 0 else if (ultimo.estaCompletado()) 100 else ultimo.porcentaje()
                    FilaListaTv(
                        id = "series:${fav.streamId}",
                        titulo = fav.nombre,
                        etiqueta = etiqueta,
                        porcentajeProgreso = pct
                    )
                }
                else -> FilaListaTv(id = "${fav.tipoStream}:${fav.streamId}", titulo = fav.nombre)
            }
        }

        adaptadorElementos.actualizar(filas, idActivo = null)
        if (filas.isEmpty()) {
            textoListaVacia.setText(R.string.sin_favoritos)
            textoListaVacia.visibility = View.VISIBLE
        } else {
            textoListaVacia.visibility = View.GONE
            if (enfocarPrimero) {
                listaElementos.post { listaElementos.layoutManager?.findViewByPosition(0)?.requestFocus() }
            }
        }
    }

    private fun cargarCategoriasLive() {
        val creds: CredencialesXtream = credencialesActivas ?: run {
            textoListaVacia.setText(R.string.estado_sin_sesion)
            textoListaVacia.visibility = View.VISIBLE
            return
        }

        if (categoriasLiveCargadas) {
            mostrarCategoriasLive(cacheCategoriasLive)
            return
        }

        textoListaVacia.visibility = View.GONE
        indicadorCarga.visibility = View.VISIBLE
        adaptadorCategorias.actualizar(emptyList(), null)
        adaptadorElementos.actualizar(emptyList(), null)

        trabajoCarga?.cancel()
        trabajoCarga = alcanceUi.launch {
            val obtenidas: List<CategoriaIptv> = clienteXtream.obtenerCategorias(creds, TipoContenido.LIVE)
            indicadorCarga.visibility = View.GONE
            cacheCategoriasLive.clear()
            cacheCategoriasLive.addAll(obtenidas)
            categoriasLiveCargadas = true
            mostrarCategoriasLive(obtenidas)
        }
    }

    private fun mostrarCategoriasLive(categorias: List<CategoriaIptv>) {
        val filasCat: List<FilaListaTv> = categorias.map { FilaListaTv(id = it.id, titulo = it.nombre) }
        adaptadorCategorias.actualizar(filasCat, idActivo = categorias.firstOrNull()?.id)

        val primera: CategoriaIptv? = categorias.firstOrNull()
        if (primera != null) {
            seleccionarCategoriaLive(primera.id)
        } else {
            textoListaVacia.text = "No se encontraron categorias"
            textoListaVacia.visibility = View.VISIBLE
        }
    }

    private fun seleccionarCategoriaLive(idCategoria: String) {
        val creds: CredencialesXtream = credencialesActivas ?: return
        categoriaLiveSeleccionadaId = idCategoria
        filtroBusquedaLista = ""
        adaptadorCategorias.marcarSeleccionado(idCategoria)

        val cacheados: List<ElementoCatalogo>? = cacheCanalesLivePorCategoria[idCategoria]
        if (cacheados != null) {
            mostrarElementosLive(cacheados)
            return
        }

        textoListaVacia.visibility = View.GONE
        indicadorCarga.visibility = View.VISIBLE
        adaptadorElementos.actualizar(emptyList(), null)

        trabajoCarga?.cancel()
        trabajoCarga = alcanceUi.launch {
            val elementos: List<ElementoCatalogo> =
                clienteXtream.obtenerElementos(creds, TipoContenido.LIVE, idCategoria)
            indicadorCarga.visibility = View.GONE
            cacheCanalesLivePorCategoria[idCategoria] = elementos
            mostrarElementosLive(elementos)
        }
    }

    private fun mostrarElementosLive(elementos: List<ElementoCatalogo>) {
        val filtrados: List<ElementoCatalogo> = FiltradorCatalogo.filtrarPorTexto(elementos, filtroBusquedaLista)
        elementosLiveVisibles = filtrados
        val filas: List<FilaListaTv> = filtrados.map { el ->
            val etiqueta: String = if (GestorFavoritos.esFavorito(favoritos, "live", el.id)) "FAV" else ""
            FilaListaTv(id = el.id, titulo = el.nombre, etiqueta = etiqueta)
        }
        adaptadorElementos.actualizar(filas, idActivo = null)

        if (filas.isEmpty()) {
            textoListaVacia.text = "Sin resultados"
            textoListaVacia.visibility = View.VISIBLE
        } else {
            textoListaVacia.visibility = View.GONE
        }
    }

    private fun manejarPulsacionLista(posicion: Int) {
        val creds: CredencialesXtream = credencialesActivas ?: run {
            Toast.makeText(this, R.string.estado_sin_sesion, Toast.LENGTH_SHORT).show()
            return
        }

        if (pestanaActual == Pestana.FAVORITOS) {
            val fav: CanalFavorito = favoritosVisibles.getOrNull(posicion) ?: return
            when (fav.tipoStream) {
                "live" -> {
                    val soloLive: List<CanalFavorito> = favoritosVisibles.filter { it.tipoStream == "live" }
                    val indiceLive: Int = soloLive.indexOfFirst { it.streamId == fav.streamId }.coerceAtLeast(0)
                    val titulos = ArrayList(soloLive.map { it.nombre })
                    val urls = ArrayList(
                        soloLive.map {
                            AnalizadorCredenciales.construirUrlStream(
                                creds,
                                TipoContenido.LIVE,
                                it.streamId,
                                it.extension,
                                usarHls
                            )
                        }
                    )
                    lanzarReproductorLive(titulos, urls, indiceLive)
                }
                "movie" -> {
                    lanzarPelicula(creds, fav.streamId, fav.nombre, fav.extension, reiniciar = false)
                }
                "series" -> {
                    abrirDetalleSerie(fav.streamId, fav.nombre)
                }
            }
            return
        }

        val titulos = ArrayList(elementosLiveVisibles.map { it.nombre })
        val urls = ArrayList(
            elementosLiveVisibles.map {
                AnalizadorCredenciales.construirUrlStream(creds, TipoContenido.LIVE, it.id, it.extension, usarHls)
            }
        )
        lanzarReproductorLive(titulos, urls, posicion)
    }

    private fun manejarMenuFavoritoLista(posicion: Int) {
        if (pestanaActual == Pestana.FAVORITOS) {
            val fav: CanalFavorito = favoritosVisibles.getOrNull(posicion) ?: return
            AlertDialog.Builder(this, R.style.TemaDialogoOscuro)
                .setTitle(fav.nombre)
                .setItems(arrayOf("Quitar de Favoritos")) { _, _ ->
                    favoritos = GestorFavoritos.eliminar(favoritos, fav.tipoStream, fav.streamId)
                    repositorio.guardarFavoritos(favoritos)
                    renderizarFavoritos(enfocarPrimero = false)
                    Toast.makeText(this, "Quitado de Favoritos", Toast.LENGTH_SHORT).show()
                }
                .show()
            return
        }

        val el: ElementoCatalogo = elementosLiveVisibles.getOrNull(posicion) ?: return
        val candidato: CanalFavorito = GestorFavoritos.crearDesdeElemento(el)
        val yaEsFav: Boolean = GestorFavoritos.esFavorito(favoritos, candidato.tipoStream, candidato.streamId)
        val textoAccion: String = if (yaEsFav) "Quitar de Favoritos" else "Anadir a Favoritos"

        AlertDialog.Builder(this, R.style.TemaDialogoOscuro)
            .setTitle(el.nombre)
            .setItems(arrayOf(textoAccion)) { _, _ ->
                favoritos = if (yaEsFav) {
                    GestorFavoritos.eliminar(favoritos, candidato.tipoStream, candidato.streamId)
                } else {
                    GestorFavoritos.agregar(favoritos, candidato)
                }
                repositorio.guardarFavoritos(favoritos)
                mostrarElementosLive(elementosLiveVisibles)
                Toast.makeText(
                    this,
                    if (yaEsFav) "Quitado de Favoritos" else "Guardado en Favoritos",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .show()
    }

    private fun solicitarEpgBajoDemandaSiAplica(posicion: Int) {
        trabajoEpg?.cancel()
        textoEpgActual.text = ""

        val creds: CredencialesXtream = credencialesActivas ?: return
        val idCanalLive: String = when (pestanaActual) {
            Pestana.FAVORITOS -> {
                val fav: CanalFavorito = favoritosVisibles.getOrNull(posicion) ?: return
                if (fav.tipoStream != "live") return
                fav.streamId
            }
            Pestana.LIVE -> {
                val el: ElementoCatalogo = elementosLiveVisibles.getOrNull(posicion) ?: return
                el.id
            }
            else -> return
        }

        trabajoEpg = alcanceUi.launch {
            delay(350L)
            val programa = clienteXtream.obtenerEpgCorto(creds, idCanalLive)
            if (programa != null) {
                val horario: String = if (programa.inicio.isNotBlank() && programa.fin.isNotBlank()) {
                    " (${programa.inicio}-${programa.fin})"
                } else {
                    ""
                }
                textoEpgActual.text = "Ahora: ${programa.titulo}$horario"
            }
        }
    }

    private fun mostrarDialogoBusquedaLista() {
        val campo = EditText(this).apply {
            hint = "Escribe parte del nombre..."
            setText(filtroBusquedaLista)
            setSingleLine(true)
            setTextColor(getColor(R.color.texto_principal))
            setHintTextColor(getColor(R.color.texto_secundario))
            setPadding(24, 18, 24, 18)
        }

        AlertDialog.Builder(this, R.style.TemaDialogoOscuro)
            .setTitle("Buscar en ${pestanaActual.name}")
            .setView(campo)
            .setPositiveButton("Buscar") { _, _ ->
                aplicarBusquedaLista(campo.text.toString().trim())
            }
            .setNeutralButton("Limpiar") { _, _ ->
                aplicarBusquedaLista("")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun aplicarBusquedaLista(consulta: String) {
        filtroBusquedaLista = consulta
        if (pestanaActual == Pestana.FAVORITOS) {
            renderizarFavoritos(enfocarPrimero = false)
            return
        }

        val creds: CredencialesXtream = credencialesActivas ?: return
        if (consulta.isBlank()) {
            val catActual: String = categoriaLiveSeleccionadaId ?: cacheCategoriasLive.firstOrNull()?.id ?: return
            seleccionarCategoriaLive(catActual)
            return
        }

        indicadorCarga.visibility = View.VISIBLE
        trabajoCarga?.cancel()
        trabajoCarga = alcanceUi.launch {
            val todos: List<ElementoCatalogo> =
                clienteXtream.obtenerElementos(creds, TipoContenido.LIVE, idCategoria = null)
            indicadorCarga.visibility = View.GONE
            mostrarElementosLive(todos)
        }
    }

    private fun abrirDetalleSerie(idSerie: String, nombreSerie: String) {
        val intent = Intent(this, ActividadDetalleSerie::class.java).apply {
            putExtra(ActividadDetalleSerie.EXTRA_ID_SERIE, idSerie)
            putExtra(ActividadDetalleSerie.EXTRA_NOMBRE_SERIE, nombreSerie)
        }
        startActivity(intent)
    }

    private fun lanzarPelicula(
        creds: CredencialesXtream,
        idPelicula: String,
        nombre: String,
        extension: String,
        reiniciar: Boolean
    ) {
        val url: String = AnalizadorCredenciales.construirUrlStream(
            creds,
            TipoContenido.PELICULA,
            idPelicula,
            extension,
            usarHls
        )
        val intent = Intent(this, ActividadReproductor::class.java).apply {
            putStringArrayListExtra(ActividadReproductor.EXTRA_TITULOS, arrayListOf(nombre))
            putStringArrayListExtra(ActividadReproductor.EXTRA_URLS, arrayListOf(url))
            putExtra(ActividadReproductor.EXTRA_INDICE_INICIAL, 0)
            putExtra(ActividadReproductor.EXTRA_ES_LIVE, false)
            putStringArrayListExtra(ActividadReproductor.EXTRA_IDS_CONTENIDO, arrayListOf(idPelicula))
            putExtra(ActividadReproductor.EXTRA_TIPO_PROGRESO, "movie")
            putExtra(ActividadReproductor.EXTRA_REINICIAR_POSICION, reiniciar)
        }
        startActivity(intent)
    }

    private fun lanzarReproductorLive(
        titulos: ArrayList<String>,
        urls: ArrayList<String>,
        indiceInicial: Int
    ) {
        val intent = Intent(this, ActividadReproductor::class.java).apply {
            putStringArrayListExtra(ActividadReproductor.EXTRA_TITULOS, titulos)
            putStringArrayListExtra(ActividadReproductor.EXTRA_URLS, urls)
            putExtra(ActividadReproductor.EXTRA_INDICE_INICIAL, indiceInicial)
            putExtra(ActividadReproductor.EXTRA_ES_LIVE, true)
        }
        startActivity(intent)
    }

    private fun limpiarCachesCatalogo() {
        cacheCategoriasLive.clear()
        categoriasLiveCargadas = false
        cacheCanalesLivePorCategoria.clear()
        cacheCatalogoUnificado.clear()
    }

    private fun tipoParaPestana(pestana: Pestana): TipoContenido? = when (pestana) {
        Pestana.LIVE -> TipoContenido.LIVE
        Pestana.PELICULAS -> TipoContenido.PELICULA
        Pestana.SERIES -> TipoContenido.SERIE
        Pestana.FAVORITOS, Pestana.AJUSTES -> null
    }

    private fun rellenarCamposAjustes(creds: CredencialesXtream) {
        entradaServidor.setText(creds.servidor)
        entradaUsuario.setText(creds.usuario)
        entradaContrasena.setText(creds.contrasena)
    }

    private fun actualizarTextoBotonHls() {
        botonFormatoHls.text = if (usarHls) {
            "Formato LIVE: HLS (.m3u8)"
        } else {
            "Formato LIVE: MPEG-TS (.ts)"
        }
    }

    private fun actualizarTextoBotonIdioma() {
        botonFiltroIdioma.text = if (soloEspanolActivo) "Idioma: Espanol" else "Idioma: Todos"
        botonFiltroIdioma.isSelected = soloEspanolActivo
    }

    private fun actualizarTextoCuenta() {
        val info: InfoCuentaXtream? = infoCuentaActiva
        val creds: CredencialesXtream? = credencialesActivas
        textoInfoCuenta.text = if (info != null && creds != null) {
            "Conectado a ${creds.servidor} · Estado: ${info.estado} · Conexiones: ${info.conexionesActivas}/${info.conexionesMaximas}"
        } else {
            "Estado de cuenta: Sin sesion"
        }
    }

    private class AdaptadorLetrasAz(
        private val letras: List<String>,
        private val alPulsarLetra: (String) -> Unit
    ) : RecyclerView.Adapter<AdaptadorLetrasAz.ContenedorLetra>() {

        override fun onCreateViewHolder(padre: ViewGroup, tipoVista: Int): ContenedorLetra {
            val d: Float = padre.resources.displayMetrics.density
            val vista = TextView(padre.context).apply {
                setBackgroundResource(R.drawable.selector_pestana)
                setTextColor(padre.context.getColor(R.color.texto_principal))
                textSize = 11f
                gravity = Gravity.CENTER
                isFocusable = true
                isClickable = true
                layoutParams = ViewGroup.MarginLayoutParams((28 * d).toInt(), (26 * d).toInt()).apply {
                    marginEnd = (4 * d).toInt()
                }
            }
            return ContenedorLetra(vista)
        }

        override fun onBindViewHolder(holder: ContenedorLetra, posicion: Int) {
            val letra: String = letras[posicion]
            holder.texto.text = letra
            holder.texto.setOnClickListener { alPulsarLetra(letra) }
        }

        override fun getItemCount(): Int = letras.size

        class ContenedorLetra(val texto: TextView) : RecyclerView.ViewHolder(texto)
    }
}
