package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.ProgresoReproduccion
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Logica pura de serializacion, consulta y formateo del progreso de peliculas y series.
 */
object GestorProgreso {

    /**
     * Deserializa un JSON con la lista de progresos guardados.
     *
     * @param contenidoJson Cadena JSON leida de progreso.json.
     * @return Mapa indexado por clave ("movie:id" o "episode:id").
     */
    fun deserializarJson(contenidoJson: String): Map<String, ProgresoReproduccion> {
        if (contenidoJson.isBlank()) return emptyMap()
        return try {
            val arreglo = JSONArray(contenidoJson)
            val resultado: LinkedHashMap<String, ProgresoReproduccion> = linkedMapOf()
            for (i in 0 until arreglo.length()) {
                val obj: JSONObject = arreglo.optJSONObject(i) ?: continue
                val tipo: String = obj.optString("tipo", "").trim().lowercase()
                val idContenido: String = obj.optString("id_contenido", "").trim()
                if (idContenido.isEmpty() || (tipo != "movie" && tipo != "episode")) continue

                val idSerieCrudo: String = if (obj.isNull("id_serie")) {
                    ""
                } else {
                    obj.optString("id_serie", "").trim()
                }
                val progreso = ProgresoReproduccion(
                    tipo = tipo,
                    idContenido = idContenido,
                    idSerie = idSerieCrudo.ifBlank { null },
                    temporada = obj.optInt("temporada", 0),
                    numeroEpisodio = obj.optInt("numero_episodio", 0),
                    posicionMs = obj.optLong("posicion_ms", 0L).coerceAtLeast(0L),
                    duracionMs = obj.optLong("duracion_ms", 0L).coerceAtLeast(0L),
                    actualizadoEnMs = obj.optLong("actualizado_en_ms", 0L)
                )
                resultado[progreso.clave()] = progreso
            }
            resultado
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Serializa el mapa de progresos a JSON legible ordenado por fecha mas reciente.
     *
     * @param progresos Mapa de progresos actuales.
     * @return Cadena JSON lista para persistir.
     */
    fun serializarJson(progresos: Map<String, ProgresoReproduccion>): String {
        val ordenados: List<ProgresoReproduccion> =
            progresos.values.sortedByDescending { it.actualizadoEnMs }
        val arreglo = JSONArray()
        for (p in ordenados) {
            val obj = JSONObject().apply {
                put("tipo", p.tipo)
                put("id_contenido", p.idContenido)
                put("id_serie", p.idSerie ?: JSONObject.NULL)
                put("temporada", p.temporada)
                put("numero_episodio", p.numeroEpisodio)
                put("posicion_ms", p.posicionMs)
                put("duracion_ms", p.duracionMs)
                put("actualizado_en_ms", p.actualizadoEnMs)
            }
            arreglo.put(obj)
        }
        return arreglo.toString(2) + "\n"
    }

    /**
     * Devuelve el progreso guardado para una pelicula o episodio concreto.
     *
     * @param progresos Mapa de progresos.
     * @param tipo "movie" o "episode".
     * @param idContenido Identificador del elemento.
     * @return ProgresoReproduccion o null si no se ha reproducido.
     */
    fun obtenerProgreso(
        progresos: Map<String, ProgresoReproduccion>,
        tipo: String,
        idContenido: String
    ): ProgresoReproduccion? {
        return progresos["${tipo.lowercase()}:${idContenido.trim()}"]
    }

    /**
     * Inserta o actualiza el progreso de un elemento devolviendo un nuevo mapa.
     *
     * @param progresos Mapa actual.
     * @param nuevo Progreso a registrar.
     * @return Nuevo mapa con el registro actualizado.
     */
    fun registrar(
        progresos: Map<String, ProgresoReproduccion>,
        nuevo: ProgresoReproduccion
    ): Map<String, ProgresoReproduccion> {
        val copia: LinkedHashMap<String, ProgresoReproduccion> = LinkedHashMap(progresos)
        copia[nuevo.clave()] = nuevo
        return copia
    }

    /**
     * Elimina el progreso guardado de un elemento concreto.
     *
     * @param progresos Mapa actual.
     * @param tipo "movie" o "episode".
     * @param idContenido Identificador a limpiar.
     * @return Nuevo mapa sin ese elemento.
     */
    fun eliminar(
        progresos: Map<String, ProgresoReproduccion>,
        tipo: String,
        idContenido: String
    ): Map<String, ProgresoReproduccion> {
        val copia: LinkedHashMap<String, ProgresoReproduccion> = LinkedHashMap(progresos)
        copia.remove("${tipo.lowercase()}:${idContenido.trim()}")
        return copia
    }

    /**
     * Busca el episodio reproducido mas recientemente dentro de una serie.
     *
     * @param progresos Mapa completo de progresos.
     * @param idSerie Identificador de la serie.
     * @return Progreso del ultimo episodio visto de esa serie, o null si nunca se vio.
     */
    fun obtenerUltimoEpisodioDeSerie(
        progresos: Map<String, ProgresoReproduccion>,
        idSerie: String
    ): ProgresoReproduccion? {
        return progresos.values
            .filter { it.tipo == "episode" && it.idSerie == idSerie }
            .maxByOrNull { it.actualizadoEnMs }
    }

    /**
     * Formatea una etiqueta corta de estado ("Visto" o "24:15 / 52:00").
     *
     * @param progreso Registro de progreso.
     * @return Texto compacto para mostrar en episodios o favoritos.
     */
    fun formatearEstadoCorto(progreso: ProgresoReproduccion): String {
        if (progreso.estaCompletado()) return "Visto"
        if (progreso.duracionMs <= 0L) return ""
        return "${formatearTiempo(progreso.posicionMs)} / ${formatearTiempo(progreso.duracionMs)}"
    }

    /**
     * Formatea milisegundos como mm:ss o h:mm:ss.
     *
     * @param ms Milisegundos.
     * @return Cadena legible de tiempo.
     */
    fun formatearTiempo(ms: Long): String {
        val totalSegundos: Long = (ms / 1000L).coerceAtLeast(0L)
        val horas: Long = totalSegundos / 3600L
        val minutos: Long = (totalSegundos % 3600L) / 60L
        val segundos: Long = totalSegundos % 60L
        return if (horas > 0) {
            String.format(Locale.US, "%d:%02d:%02d", horas, minutos, segundos)
        } else {
            String.format(Locale.US, "%02d:%02d", minutos, segundos)
        }
    }
}
