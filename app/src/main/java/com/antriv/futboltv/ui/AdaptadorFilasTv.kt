package com.antriv.futboltv.ui

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.antriv.futboltv.R

/**
 * Elemento generico pintable en una lista optimizada para D-pad de television.
 *
 * @property id Identificador unico del elemento.
 * @property titulo Texto principal de la fila.
 * @property etiqueta Etiqueta corta mostrada a la derecha (ej. "FAV", "LIVE", "SERIE · T2E05").
 * @property porcentajeProgreso Porcentaje 0..100 para mostrar barra de progreso visual (0 oculta la barra).
 */
data class FilaListaTv(
    val id: String,
    val titulo: String,
    val etiqueta: String = "",
    val porcentajeProgreso: Int = 0
)

/**
 * Adaptador ligero para listas de categorias, canales LIVE y Favoritos con barra de progreso.
 *
 * @property alPulsar Accion al pulsar OK en una fila.
 * @property alEnfocar Accion opcional al enfocar una fila con el mando.
 * @property alPulsarOpciones Accion opcional con pulsacion larga en OK o tecla Menu.
 */
class AdaptadorFilasTv(
    private val alPulsar: (Int, FilaListaTv) -> Unit,
    private val alEnfocar: ((Int, FilaListaTv) -> Unit)? = null,
    private val alPulsarOpciones: ((Int, FilaListaTv) -> Unit)? = null
) : RecyclerView.Adapter<AdaptadorFilasTv.ContenedorFila>() {

    private var elementos: List<FilaListaTv> = emptyList()
    private var idSeleccionado: String? = null

    fun actualizar(nuevasFilas: List<FilaListaTv>, idActivo: String? = idSeleccionado) {
        elementos = nuevasFilas
        idSeleccionado = idActivo
        notifyDataSetChanged()
    }

    fun marcarSeleccionado(idActivo: String?) {
        idSeleccionado = idActivo
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(padre: ViewGroup, tipoVista: Int): ContenedorFila {
        val vista: View = LayoutInflater.from(padre.context).inflate(R.layout.item_fila_tv, padre, false)
        return ContenedorFila(vista)
    }

    override fun onBindViewHolder(holder: ContenedorFila, posicion: Int) {
        holder.vincular(posicion, elementos[posicion])
    }

    override fun getItemCount(): Int = elementos.size

    inner class ContenedorFila(vistaItem: View) : RecyclerView.ViewHolder(vistaItem) {

        private val textoTitulo: TextView = vistaItem.findViewById(R.id.texto_titulo_fila)
        private val textoEtiqueta: TextView = vistaItem.findViewById(R.id.texto_etiqueta_fila)
        private val barraProgreso: ProgressBar = vistaItem.findViewById(R.id.barra_progreso_fila)

        fun vincular(posicion: Int, fila: FilaListaTv) {
            textoTitulo.text = fila.titulo
            textoEtiqueta.text = fila.etiqueta
            textoEtiqueta.visibility = if (fila.etiqueta.isBlank()) View.GONE else View.VISIBLE
            itemView.isSelected = (fila.id == idSeleccionado)

            if (fila.porcentajeProgreso > 0) {
                barraProgreso.progress = fila.porcentajeProgreso.coerceIn(3, 100)
                barraProgreso.visibility = View.VISIBLE
            } else {
                barraProgreso.visibility = View.GONE
            }

            itemView.setOnClickListener { alPulsar(posicion, fila) }

            if (alPulsarOpciones != null) {
                itemView.setOnLongClickListener {
                    alPulsarOpciones.invoke(posicion, fila)
                    true
                }
                itemView.setOnKeyListener { _, codigoTecla, evento ->
                    if (codigoTecla == KeyEvent.KEYCODE_MENU && evento.action == KeyEvent.ACTION_UP) {
                        alPulsarOpciones.invoke(posicion, fila)
                        true
                    } else {
                        false
                    }
                }
            } else {
                itemView.setOnLongClickListener(null)
                itemView.setOnKeyListener(null)
            }

            itemView.setOnFocusChangeListener { _, tieneFoco ->
                if (tieneFoco) {
                    alEnfocar?.invoke(posicion, fila)
                }
            }
        }
    }
}
