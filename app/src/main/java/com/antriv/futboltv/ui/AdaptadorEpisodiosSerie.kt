package com.antriv.futboltv.ui

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.antriv.futboltv.R
import com.antriv.futboltv.dominio.GestorProgreso
import com.antriv.futboltv.modelo.EpisodioSerie
import com.antriv.futboltv.modelo.ProgresoReproduccion

/**
 * Adaptador de episodios de una serie mostrando el estado y la barra de progreso visual
 * en cada capitulo reproducido o en curso.
 *
 * @property alPulsar Accion al pulsar OK sobre un episodio.
 * @property alAbrirOpciones Accion con pulsacion larga o tecla Menu sobre un episodio.
 */
class AdaptadorEpisodiosSerie(
    private val alPulsar: (EpisodioSerie) -> Unit,
    private val alAbrirOpciones: (EpisodioSerie) -> Unit
) : RecyclerView.Adapter<AdaptadorEpisodiosSerie.ContenedorEpisodio>() {

    private var episodios: List<EpisodioSerie> = emptyList()
    private var progresos: Map<String, ProgresoReproduccion> = emptyMap()
    private var idUltimoVisto: String? = null

    /**
     * Actualiza los episodios visibles de la temporada actual y su mapa de progreso.
     *
     * @param nuevosEpisodios Episodios de la temporada seleccionada.
     * @param mapaProgresos Mapa global de progresos.
     * @param ultimoIdVisto Identificador del ultimo episodio reproducido de la serie.
     */
    fun actualizar(
        nuevosEpisodios: List<EpisodioSerie>,
        mapaProgresos: Map<String, ProgresoReproduccion>,
        ultimoIdVisto: String?
    ) {
        episodios = nuevosEpisodios
        progresos = mapaProgresos
        idUltimoVisto = ultimoIdVisto
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(padre: ViewGroup, tipoVista: Int): ContenedorEpisodio {
        val vista: View = LayoutInflater.from(padre.context)
            .inflate(R.layout.item_episodio_serie, padre, false)
        return ContenedorEpisodio(vista)
    }

    override fun onBindViewHolder(holder: ContenedorEpisodio, posicion: Int) {
        holder.vincular(episodios[posicion])
    }

    override fun getItemCount(): Int = episodios.size

    inner class ContenedorEpisodio(vistaItem: View) : RecyclerView.ViewHolder(vistaItem) {

        private val textoTitulo: TextView = vistaItem.findViewById(R.id.texto_titulo_episodio)
        private val textoEstado: TextView = vistaItem.findViewById(R.id.texto_estado_episodio)
        private val barraProgreso: ProgressBar = vistaItem.findViewById(R.id.barra_progreso_episodio)

        fun vincular(episodio: EpisodioSerie) {
            val etiquetaCap = "T${episodio.temporada}E${episodio.numero}"
            val tituloLimpio: String = if (episodio.titulo.contains(etiquetaCap, ignoreCase = true)) {
                episodio.titulo
            } else {
                "$etiquetaCap · ${episodio.titulo}"
            }
            textoTitulo.text = tituloLimpio

            val progreso: ProgresoReproduccion? =
                GestorProgreso.obtenerProgreso(progresos, "episode", episodio.id)

            itemView.isSelected = (episodio.id == idUltimoVisto)

            if (progreso != null && (progreso.porcentaje() > 0 || progreso.estaCompletado())) {
                val prefijoUltimo: String = if (episodio.id == idUltimoVisto && !progreso.estaCompletado()) {
                    "Seguir · "
                } else {
                    ""
                }
                textoEstado.text = prefijoUltimo + GestorProgreso.formatearEstadoCorto(progreso)
                textoEstado.visibility = View.VISIBLE
                barraProgreso.progress = if (progreso.estaCompletado()) 100 else progreso.porcentaje().coerceAtLeast(3)
                barraProgreso.visibility = View.VISIBLE
            } else {
                textoEstado.text = ""
                textoEstado.visibility = View.GONE
                barraProgreso.visibility = View.GONE
            }

            itemView.setOnClickListener { alPulsar(episodio) }
            itemView.setOnLongClickListener {
                alAbrirOpciones(episodio)
                true
            }
            itemView.setOnKeyListener { _, codigoTecla, evento ->
                if (codigoTecla == KeyEvent.KEYCODE_MENU && evento.action == KeyEvent.ACTION_UP) {
                    alAbrirOpciones(episodio)
                    true
                } else {
                    false
                }
            }
        }
    }
}
