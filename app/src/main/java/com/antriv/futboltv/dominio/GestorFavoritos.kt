package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.CanalFavorito
import com.antriv.futboltv.modelo.ElementoCatalogo
import com.antriv.futboltv.modelo.TipoContenido
import org.json.JSONArray
import org.json.JSONObject

/**
 * Logica pura de gestion y serializacion JSON de favoritos (canales LIVE, peliculas y series),
 * manteniendo retrocompatibilidad con favoritos.json del cliente de PC.
 */
object GestorFavoritos {

    private val TIPOS_VALIDOS: Set<String> = setOf("live", "movie", "series")

    /**
     * Deserializa un texto JSON con el formato de favoritos.json.
     *
     * @param contenidoJson Cadena JSON con una lista de objetos favorito.
     * @return Lista deduplicada y ordenada alfabeticamente por nombre.
     */
    fun deserializarJson(contenidoJson: String): List<CanalFavorito> {
        if (contenidoJson.isBlank()) return emptyList()
        return try {
            val arreglo = JSONArray(contenidoJson)
            val lista: MutableList<CanalFavorito> = mutableListOf()
            val clavesVistas: MutableSet<Pair<String, String>> = mutableSetOf()

            for (i in 0 until arreglo.length()) {
                val obj: JSONObject = arreglo.optJSONObject(i) ?: continue
                val streamId: String = obj.optString("stream_id", "").trim()
                val nombre: String = obj.optString("nombre", "").trim()
                val tipoStream: String = obj.optString("tipo_stream", "live").trim().lowercase()
                val extension: String = obj.optString("extension", if (tipoStream == "series") "" else "ts").trim()
                val epgCrudo: String = if (obj.isNull("epg_channel_id")) {
                    ""
                } else {
                    obj.optString("epg_channel_id", "").trim().lowercase()
                }
                val epgId: String? = epgCrudo.ifBlank { null }

                if (streamId.isEmpty() || nombre.isEmpty()) continue
                if (tipoStream !in TIPOS_VALIDOS) continue

                val favorito = CanalFavorito(
                    streamId = streamId,
                    nombre = nombre,
                    tipoStream = tipoStream,
                    extension = extension,
                    epgChannelId = epgId
                )
                if (clavesVistas.add(favorito.clave())) {
                    lista.add(favorito)
                }
            }
            lista.sortedBy { it.nombre.lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Serializa una lista de favoritos al formato JSON ordenado compatible con PC.
     *
     * @param favoritos Lista de favoritos a guardar.
     * @return Cadena JSON formateada.
     */
    fun serializarJson(favoritos: List<CanalFavorito>): String {
        val ordenados: List<CanalFavorito> = favoritos.sortedBy { it.nombre.lowercase() }
        val arreglo = JSONArray()
        for (canal in ordenados) {
            val obj = JSONObject().apply {
                put("stream_id", canal.streamId)
                put("nombre", canal.nombre)
                put("tipo_stream", canal.tipoStream)
                put("extension", canal.extension)
                put("epg_channel_id", canal.epgChannelId ?: JSONObject.NULL)
            }
            arreglo.put(obj)
        }
        return arreglo.toString(2) + "\n"
    }

    /**
     * Convierte un ElementoCatalogo (LIVE, PELICULA o SERIE) en CanalFavorito.
     *
     * @param elemento Elemento del catalogo.
     * @return CanalFavorito listo para guardar.
     */
    fun crearDesdeElemento(elemento: ElementoCatalogo): CanalFavorito {
        val tipoStream: String = when (elemento.tipo) {
            TipoContenido.LIVE -> "live"
            TipoContenido.PELICULA -> "movie"
            TipoContenido.SERIE -> "series"
        }
        val extension: String = when (elemento.tipo) {
            TipoContenido.LIVE -> "ts"
            TipoContenido.PELICULA -> elemento.extension.ifBlank { "mp4" }
            TipoContenido.SERIE -> ""
        }
        return CanalFavorito(
            streamId = elemento.id,
            nombre = elemento.nombre,
            tipoStream = tipoStream,
            extension = extension,
            epgChannelId = elemento.idEpg?.lowercase()
        )
    }

    /**
     * Comprueba si un elemento ya pertenece a la lista de favoritos.
     *
     * @param favoritos Lista actual.
     * @param tipoStream Tipo ("live", "movie" o "series").
     * @param streamId Identificador del stream o serie.
     * @return true si existe en favoritos.
     */
    fun esFavorito(favoritos: List<CanalFavorito>, tipoStream: String, streamId: String): Boolean {
        val clave: Pair<String, String> = tipoStream.trim().lowercase() to streamId.trim()
        return favoritos.any { it.clave() == clave }
    }

    /**
     * Anade un favorito sin duplicados y devuelve la lista ordenada alfabeticamente.
     *
     * @param favoritos Lista actual.
     * @param nuevo Favorito a anadir.
     * @return Nueva lista ordenada.
     */
    fun agregar(favoritos: List<CanalFavorito>, nuevo: CanalFavorito): List<CanalFavorito> {
        val sinDuplicado: List<CanalFavorito> = favoritos.filter { it.clave() != nuevo.clave() }
        return (sinDuplicado + nuevo).sortedBy { it.nombre.lowercase() }
    }

    /**
     * Elimina un favorito de la lista por tipo e identificador.
     *
     * @param favoritos Lista actual.
     * @param tipoStream Tipo ("live", "movie" o "series").
     * @param streamId Identificador a eliminar.
     * @return Nueva lista sin el favorito indicado.
     */
    fun eliminar(favoritos: List<CanalFavorito>, tipoStream: String, streamId: String): List<CanalFavorito> {
        val clave: Pair<String, String> = tipoStream.trim().lowercase() to streamId.trim()
        return favoritos.filter { it.clave() != clave }
    }

    /**
     * Filtra los favoritos cuyo nombre contenga la consulta de busqueda.
     *
     * @param favoritos Lista completa de favoritos.
     * @param consulta Texto buscado.
     * @return Sublista coincidente.
     */
    fun filtrar(favoritos: List<CanalFavorito>, consulta: String): List<CanalFavorito> {
        val texto: String = consulta.trim().lowercase()
        if (texto.isEmpty()) return favoritos
        return favoritos.filter { it.nombre.lowercase().contains(texto) }
    }
}
