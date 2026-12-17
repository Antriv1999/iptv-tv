package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.CategoriaIptv
import com.antriv.futboltv.modelo.ElementoCatalogo
import com.antriv.futboltv.modelo.EpisodioSerie
import com.antriv.futboltv.modelo.InfoCuentaXtream
import com.antriv.futboltv.modelo.ProgramaEpgCorto
import com.antriv.futboltv.modelo.TipoContenido
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * Parsers puros para las respuestas JSON de la API Xtream Codes (player_api.php).
 */
object AnalizadorRespuestasXtream {

    /**
     * Analiza la respuesta de autenticacion de player_api.php.
     *
     * @param jsonCrudo Respuesta JSON del servidor.
     * @return InfoCuentaXtream si auth == 1, o null si fallo el login.
     */
    fun parsearInfoLogin(jsonCrudo: String): InfoCuentaXtream? {
        return try {
            val raiz = JSONObject(jsonCrudo)
            val infoUsuario: JSONObject = raiz.optJSONObject("user_info") ?: return null
            val autenticado: Int = infoUsuario.optInt("auth", 0)
            if (autenticado != 1) return null

            InfoCuentaXtream(
                estado = infoUsuario.optString("status", "Active"),
                fechaExpiracion = infoUsuario.optString("exp_date", ""),
                conexionesActivas = infoUsuario.optString("active_cons", "0"),
                conexionesMaximas = infoUsuario.optString("max_connections", "1")
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Analiza un listado de categorias (LIVE, Peliculas o Series).
     *
     * @param jsonCrudo Arreglo JSON devuelto por get_*_categories.
     * @return Lista de categorias validas.
     */
    fun parsearCategorias(jsonCrudo: String): List<CategoriaIptv> {
        return try {
            val arreglo = JSONArray(jsonCrudo)
            val categorias: MutableList<CategoriaIptv> = mutableListOf()
            for (i in 0 until arreglo.length()) {
                val obj: JSONObject = arreglo.optJSONObject(i) ?: continue
                val id: String = obj.optString("category_id", "").trim()
                val nombre: String = obj.optString("category_name", "").trim()
                if (id.isNotEmpty() && nombre.isNotEmpty()) {
                    categorias.add(CategoriaIptv(id = id, nombre = nombre))
                }
            }
            categorias
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Analiza los elementos de una categoria para LIVE, Peliculas o Series.
     *
     * @param jsonCrudo Arreglo JSON devuelto por get_live_streams, get_vod_streams o get_series.
     * @param tipo Tipo de contenido esperado.
     * @return Lista de ElementoCatalogo.
     */
    fun parsearElementos(jsonCrudo: String, tipo: TipoContenido): List<ElementoCatalogo> {
        return try {
            val arreglo = JSONArray(jsonCrudo)
            val elementos: MutableList<ElementoCatalogo> = mutableListOf()
            for (i in 0 until arreglo.length()) {
                val obj: JSONObject = arreglo.optJSONObject(i) ?: continue
                val id: String = when (tipo) {
                    TipoContenido.SERIE -> obj.optString("series_id", "").trim()
                    TipoContenido.LIVE, TipoContenido.PELICULA -> obj.optString("stream_id", "").trim()
                }
                val nombre: String = obj.optString("name", "").trim()
                if (id.isEmpty() || nombre.isEmpty()) continue

                val extension: String = when (tipo) {
                    TipoContenido.LIVE -> "ts"
                    TipoContenido.PELICULA -> obj.optString("container_extension", "mp4").trim().ifBlank { "mp4" }
                    TipoContenido.SERIE -> ""
                }
                val idCategoria: String = obj.optString("category_id", "").trim()
                val idEpg: String? = obj.optString("epg_channel_id", "").trim().ifBlank { null }
                val clavePoster: String = if (tipo == TipoContenido.SERIE) "cover" else "stream_icon"
                val urlPosterCruda: String? = if (obj.isNull(clavePoster)) null else obj.optString(clavePoster, "")
                val urlPoster: String? = FiltradorCatalogo.limpiarUrlPoster(urlPosterCruda)

                elementos.add(
                    ElementoCatalogo(
                        id = id,
                        nombre = nombre,
                        tipo = tipo,
                        extension = extension,
                        idCategoria = idCategoria,
                        idEpg = idEpg,
                        urlPoster = urlPoster
                    )
                )
            }
            elementos
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Analiza las temporadas y episodios devueltos por get_series_info.
     *
     * @param jsonCrudo Objeto JSON de detalle de serie.
     * @return Lista ordenada por temporada y numero de episodio.
     */
    fun parsearEpisodiosSerie(jsonCrudo: String): List<EpisodioSerie> {
        return try {
            val raiz = JSONObject(jsonCrudo)
            val mapaEpisodios: JSONObject = raiz.optJSONObject("episodes") ?: return emptyList()
            val resultado: MutableList<EpisodioSerie> = mutableListOf()

            val clavesTemporada = mapaEpisodios.keys()
            while (clavesTemporada.hasNext()) {
                val claveTemp: String = clavesTemporada.next()
                val numTemporada: Int = claveTemp.toIntOrNull() ?: 0
                val listaTemp: JSONArray = mapaEpisodios.optJSONArray(claveTemp) ?: continue

                for (i in 0 until listaTemp.length()) {
                    val ep: JSONObject = listaTemp.optJSONObject(i) ?: continue
                    val id: String = ep.optString("id", "").trim()
                    if (id.isEmpty()) continue
                    val numEp: Int = ep.optString("episode_num", "${i + 1}").toIntOrNull() ?: (i + 1)
                    val tituloCrudo: String = ep.optString("title", "").trim()
                    val titulo: String = tituloCrudo.ifBlank { "T$numTemporada E$numEp" }
                    val extension: String = ep.optString("container_extension", "mp4").trim().ifBlank { "mp4" }

                    resultado.add(
                        EpisodioSerie(
                            id = id,
                            titulo = titulo,
                            temporada = numTemporada,
                            numero = numEp,
                            extension = extension
                        )
                    )
                }
            }
            resultado.sortedWith(compareBy<EpisodioSerie> { it.temporada }.thenBy { it.numero })
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Analiza la guia corta (get_short_epg) de un canal LIVE para mostrar el programa actual.
     *
     * @param jsonCrudo Respuesta JSON del endpoint get_short_epg.
     * @return ProgramaEpgCorto si hay emision actual, o null si no hay datos.
     */
    fun parsearEpgCorto(jsonCrudo: String): ProgramaEpgCorto? {
        return try {
            val raiz = JSONObject(jsonCrudo)
            val listado: JSONArray = raiz.optJSONArray("epg_listings") ?: return null
            if (listado.length() == 0) return null

            val primero: JSONObject = listado.optJSONObject(0) ?: return null
            val tituloBase64: String = primero.optString("title", "").trim()
            if (tituloBase64.isEmpty()) return null

            val tituloDecodificado: String = decodificarBase64Seguro(tituloBase64)
            if (tituloDecodificado.isBlank()) return null

            val inicio: String = extraerHoraCorta(primero.optString("start", ""))
            val fin: String = extraerHoraCorta(primero.optString("end", ""))
            ProgramaEpgCorto(titulo = tituloDecodificado, inicio = inicio, fin = fin)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodificarBase64Seguro(cadena: String): String {
        return try {
            String(Base64.getDecoder().decode(cadena), Charsets.UTF_8).trim()
        } catch (_: Exception) {
            cadena
        }
    }

    private fun extraerHoraCorta(fechaHora: String): String {
        val limpia: String = fechaHora.trim()
        val espacio: Int = limpia.indexOf(' ')
        if (espacio in 0 until limpia.length - 5) {
            return limpia.substring(espacio + 1, espacio + 6)
        }
        return ""
    }
}
