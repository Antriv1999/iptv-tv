package com.antriv.futboltv.ui

import android.graphics.Bitmap
import android.graphics.Outline
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.antriv.futboltv.R
import com.antriv.futboltv.datos.CargadorPosters
import com.antriv.futboltv.modelo.ElementoCatalogo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Adaptador de rejilla de posters verticales (2:3) para Peliculas y Series,
 * con insignia FAV, barra de progreso inferior, carga cancelable y foco animado.
 *
 * @property cargadorPosters Gestor de descarga y cache de imagenes.
 * @property alcanceUi Scope de corutinas ligado a la actividad.
 * @property esFavoritoFn Predicado para pintar la insignia FAV en peliculas y series favoritas.
 * @property porcentajeProgresoFn Devuelve 0..100 para pintar la barra de progreso en el poster.
 * @property alPulsar Accion al pulsar OK sobre una pelicula o serie.
 * @property alPulsarOpciones Accion con pulsacion larga o tecla Menu.
 */
class AdaptadorPostersCatalogo(
    private val cargadorPosters: CargadorPosters,
    private val alcanceUi: CoroutineScope,
    private val esFavoritoFn: (ElementoCatalogo) -> Boolean,
    private val porcentajeProgresoFn: (ElementoCatalogo) -> Int,
    private val alPulsar: (ElementoCatalogo) -> Unit,
    private val alPulsarOpciones: (ElementoCatalogo) -> Unit
) : RecyclerView.Adapter<AdaptadorPostersCatalogo.ContenedorPoster>() {

    companion object {
        private const val ESCALA_ENFOCADA: Float = 1.06f
        private const val ESCALA_NORMAL: Float = 1.0f
        private const val RADIO_INTERIOR_DP: Float = 10f
        private const val DURACION_ANIMACION_MS: Long = 130L
    }

    private val interpolador: DecelerateInterpolator = DecelerateInterpolator()
    private var elementos: List<ElementoCatalogo> = emptyList()

    fun actualizar(nuevosElementos: List<ElementoCatalogo>) {
        elementos = nuevosElementos
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(padre: ViewGroup, tipoVista: Int): ContenedorPoster {
        val vista: View = LayoutInflater.from(padre.context)
            .inflate(R.layout.item_poster_catalogo, padre, false)
        return ContenedorPoster(vista)
    }

    override fun onBindViewHolder(holder: ContenedorPoster, posicion: Int) {
        holder.vincular(elementos[posicion])
    }

    override fun onViewRecycled(holder: ContenedorPoster) {
        holder.cancelarCargaPendiente()
        super.onViewRecycled(holder)
    }

    override fun getItemCount(): Int = elementos.size

    inner class ContenedorPoster(vistaItem: View) : RecyclerView.ViewHolder(vistaItem) {

        private val marcoPoster: FrameLayout = vistaItem.findViewById(R.id.marco_poster)
        private val imagenPoster: ImageView = vistaItem.findViewById(R.id.imagen_poster)
        private val textoPlaceholder: TextView = vistaItem.findViewById(R.id.texto_placeholder_poster)
        private val insigniaFav: TextView = vistaItem.findViewById(R.id.insignia_fav_poster)
        private val barraProgreso: ProgressBar = vistaItem.findViewById(R.id.barra_progreso_poster)
        private val textoTitulo: TextView = vistaItem.findViewById(R.id.texto_titulo_poster)

        private val radioPx: Float = RADIO_INTERIOR_DP * vistaItem.resources.displayMetrics.density
        private val colorTextoEnfocado: Int =
            ContextCompat.getColor(vistaItem.context, R.color.texto_principal)
        private val colorTextoNormal: Int =
            ContextCompat.getColor(vistaItem.context, R.color.texto_secundario)

        private var trabajoImagen: Job? = null

        init {
            imagenPoster.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radioPx)
                }
            }
            imagenPoster.clipToOutline = true
        }

        fun vincular(elemento: ElementoCatalogo) {
            cancelarCargaPendiente()

            textoTitulo.text = elemento.nombre
            insigniaFav.visibility = if (esFavoritoFn(elemento)) View.VISIBLE else View.GONE

            val porcentaje: Int = porcentajeProgresoFn(elemento)
            if (porcentaje > 0) {
                barraProgreso.progress = porcentaje.coerceIn(3, 100)
                barraProgreso.visibility = View.VISIBLE
            } else {
                barraProgreso.visibility = View.GONE
            }

            val url: String? = elemento.urlPoster
            imagenPoster.tag = url

            if (url == null) {
                imagenPoster.setImageDrawable(null)
                textoPlaceholder.text = elemento.nombre
                textoPlaceholder.visibility = View.VISIBLE
            } else {
                val enRam: Bitmap? = cargadorPosters.obtenerDeMemoria(url)
                if (enRam != null) {
                    imagenPoster.setImageBitmap(enRam)
                    textoPlaceholder.visibility = View.GONE
                } else {
                    imagenPoster.setImageDrawable(null)
                    textoPlaceholder.text = elemento.nombre
                    textoPlaceholder.visibility = View.VISIBLE

                    trabajoImagen = alcanceUi.launch {
                        val descargado: Bitmap? = cargadorPosters.cargarPoster(url)
                        if (imagenPoster.tag == url && descargado != null) {
                            imagenPoster.setImageBitmap(descargado)
                            textoPlaceholder.visibility = View.GONE
                        }
                    }
                }
            }

            aplicarFoco(itemView.hasFocus(), animar = false)

            itemView.setOnClickListener { alPulsar(elemento) }
            itemView.setOnLongClickListener {
                alPulsarOpciones(elemento)
                true
            }
            itemView.setOnKeyListener { _, codigoTecla, evento ->
                if (codigoTecla == KeyEvent.KEYCODE_MENU && evento.action == KeyEvent.ACTION_UP) {
                    alPulsarOpciones(elemento)
                    true
                } else {
                    false
                }
            }
            itemView.setOnFocusChangeListener { _, tieneFoco ->
                aplicarFoco(tieneFoco, animar = true)
            }
        }

        fun cancelarCargaPendiente() {
            trabajoImagen?.cancel()
            trabajoImagen = null
        }

        private fun aplicarFoco(tieneFoco: Boolean, animar: Boolean) {
            val escala: Float = if (tieneFoco) ESCALA_ENFOCADA else ESCALA_NORMAL
            textoTitulo.setTextColor(if (tieneFoco) colorTextoEnfocado else colorTextoNormal)
            itemView.z = if (tieneFoco) 8f else 0f

            if (animar) {
                marcoPoster.animate()
                    .scaleX(escala)
                    .scaleY(escala)
                    .setDuration(DURACION_ANIMACION_MS)
                    .setInterpolator(interpolador)
                    .start()
            } else {
                marcoPoster.animate().cancel()
                marcoPoster.scaleX = escala
                marcoPoster.scaleY = escala
            }
        }
    }
}
