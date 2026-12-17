package com.antriv.futboltv.datos

import android.util.JsonReader
import android.util.JsonToken
import com.antriv.futboltv.dominio.AnalizadorCredenciales
import com.antriv.futboltv.dominio.AnalizadorRespuestasXtream
import com.antriv.futboltv.dominio.FiltradorCatalogo
import com.antriv.futboltv.modelo.CategoriaIptv
import com.antriv.futboltv.modelo.CredencialesXtream
import com.antriv.futboltv.modelo.ElementoCatalogo
import com.antriv.futboltv.modelo.EpisodioSerie
import com.antriv.futboltv.modelo.InfoCuentaXtream
import com.antriv.futboltv.modelo.ProgramaEpgCorto
import com.antriv.futboltv.modelo.TipoContenido
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Cliente HTTP ligero sobre HttpURLConnection para consultar la API Xtream Codes,
 * usando lectura en streaming (JsonReader) para catalogos completos de peliculas y series.
 */
class ClienteXtream {

    companion object {
        const val USER_AGENT_API: String = "okhttp/5.0.0-alpha.2"
        const val USER_AGENT_REPRODUCTOR: String =
            "AppleCoreMedia/1.0.0.20L563 (Apple TV; U; CPU OS 16_5 like Mac OS X; en_us)"
        private const val TIMEOUT_CONEXION_MS: Int = 12_000
        private const val TIMEOUT_LECTURA_MS: Int = 25_000
    }

    /**
     * Valida las credenciales contra player_api.php y devuelve los datos basicos de cuenta.
     *
     * @param credenciales Credenciales Xtream a comprobar.
     * @return InfoCuentaXtream si la autenticacion tuvo exito, o null si fallo.
     */
    suspend fun verificarLogin(credenciales: CredencialesXtream): InfoCuentaXtream? =
        withContext(Dispatchers.IO) {
            val url: String = construirUrlApi(credenciales, accion = null)
            val cuerpo: String = ejecutarGetTexto(url) ?: return@withContext null
            AnalizadorRespuestasXtream.parsearInfoLogin(cuerpo)
        }

    /**
     * Obtiene las categorias disponibles para LIVE, Peliculas o Series.
     *
     * @param credenciales Credenciales activas.
     * @param tipo Tipo de contenido solicitado.
     * @return Lista de categorias.
     */
    suspend fun obtenerCategorias(
        credenciales: CredencialesXtream,
        tipo: TipoContenido
    ): List<CategoriaIptv> = withContext(Dispatchers.IO) {
        val accion: String = when (tipo) {
            TipoContenido.LIVE -> "get_live_categories"
            TipoContenido.PELICULA -> "get_vod_categories"
            TipoContenido.SERIE -> "get_series_categories"
        }
        val cuerpo: String = ejecutarGetTexto(construirUrlApi(credenciales, accion))
            ?: return@withContext emptyList()
        AnalizadorRespuestasXtream.parsearCategorias(cuerpo)
    }

    /**
     * Obtiene canales, peliculas o series mediante lectura JSON en streaming para
     * soportar catalogos de decenas de miles de titulos sin picos de memoria.
     *
     * @param credenciales Credenciales activas.
     * @param tipo Tipo de contenido.
     * @param idCategoria Identificador de categoria o null para traer todo el catalogo.
     * @return Lista de ElementoCatalogo con sus posters.
     */
    suspend fun obtenerElementos(
        credenciales: CredencialesXtream,
        tipo: TipoContenido,
        idCategoria: String?
    ): List<ElementoCatalogo> = withContext(Dispatchers.IO) {
        val accion: String = when (tipo) {
            TipoContenido.LIVE -> "get_live_streams"
            TipoContenido.PELICULA -> "get_vod_streams"
            TipoContenido.SERIE -> "get_series"
        }
        val extra: String = if (!idCategoria.isNullOrBlank()) {
            "&category_id=${codificar(idCategoria)}"
        } else {
            ""
        }
        val urlDestino: String = construirUrlApi(credenciales, accion) + extra

        var conexion: HttpURLConnection? = null
        try {
            conexion = abrirConexion(urlDestino, TIMEOUT_LECTURA_MS)
            if (conexion.responseCode !in 200..299) {
                return@withContext emptyList()
            }
            parsearElementosStreaming(conexion.inputStream, tipo)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conexion?.disconnect()
        }
    }

    /**
     * Obtiene las temporadas y episodios de una serie concreta.
     *
     * @param credenciales Credenciales activas.
     * @param idSerie Identificador de la serie.
     * @return Lista ordenada de episodios.
     */
    suspend fun obtenerEpisodiosSerie(
        credenciales: CredencialesXtream,
        idSerie: String
    ): List<EpisodioSerie> = withContext(Dispatchers.IO) {
        val url: String = construirUrlApi(credenciales, "get_series_info") +
            "&series_id=${codificar(idSerie)}"
        val cuerpo: String = ejecutarGetTexto(url) ?: return@withContext emptyList()
        AnalizadorRespuestasXtream.parsearEpisodiosSerie(cuerpo)
    }

    /**
     * Consulta la guia corta (programa actual) para un unico canal LIVE bajo demanda.
     *
     * @param credenciales Credenciales activas.
     * @param idCanal Identificador stream_id del canal.
     * @return ProgramaEpgCorto actual o null si el servidor no devuelve guia.
     */
    suspend fun obtenerEpgCorto(
        credenciales: CredencialesXtream,
        idCanal: String
    ): ProgramaEpgCorto? = withContext(Dispatchers.IO) {
        val url: String = construirUrlApi(credenciales, "get_short_epg") +
            "&stream_id=${codificar(idCanal)}&limit=1"
        val cuerpo: String = ejecutarGetTexto(url, timeoutLecturaMs = 6_000) ?: return@withContext null
        AnalizadorRespuestasXtream.parsearEpgCorto(cuerpo)
    }

    private fun parsearElementosStreaming(
        flujo: InputStream,
        tipo: TipoContenido
    ): List<ElementoCatalogo> {
        val resultado: MutableList<ElementoCatalogo> = ArrayList(256)
        val claveId: String = if (tipo == TipoContenido.SERIE) "series_id" else "stream_id"
        val clavePoster: String = if (tipo == TipoContenido.SERIE) "cover" else "stream_icon"

        JsonReader(InputStreamReader(flujo, Charsets.UTF_8)).use { lector ->
            lector.isLenient = true
            if (lector.peek() != JsonToken.BEGIN_ARRAY) {
                return emptyList()
            }
            lector.beginArray()
            while (lector.hasNext()) {
                if (lector.peek() != JsonToken.BEGIN_OBJECT) {
                    lector.skipValue()
                    continue
                }
                var id = ""
                var nombre = ""
                var extension = if (tipo == TipoContenido.LIVE) "ts" else "mp4"
                var idCategoria = ""
                var idEpg: String? = null
                var urlPoster: String? = null

                lector.beginObject()
                while (lector.hasNext()) {
                    when (lector.nextName()) {
                        claveId -> id = leerValorComoTexto(lector).trim()
                        "name" -> nombre = leerValorComoTexto(lector).trim()
                        "container_extension" -> {
                            val ext: String = leerValorComoTexto(lector).trim()
                            if (ext.isNotEmpty()) extension = ext
                        }
                        "category_id" -> idCategoria = leerValorComoTexto(lector).trim()
                        "epg_channel_id" -> idEpg = leerValorComoTexto(lector).trim().ifBlank { null }
                        clavePoster -> urlPoster = FiltradorCatalogo.limpiarUrlPoster(leerValorComoTexto(lector))
                        else -> lector.skipValue()
                    }
                }
                lector.endObject()

                if (id.isNotEmpty() && nombre.isNotEmpty()) {
                    resultado.add(
                        ElementoCatalogo(
                            id = id,
                            nombre = nombre,
                            tipo = tipo,
                            extension = if (tipo == TipoContenido.SERIE) "" else extension,
                            idCategoria = idCategoria,
                            idEpg = idEpg,
                            urlPoster = urlPoster
                        )
                    )
                }
            }
            lector.endArray()
        }
        return resultado
    }

    private fun leerValorComoTexto(lector: JsonReader): String {
        return when (lector.peek()) {
            JsonToken.STRING -> lector.nextString()
            JsonToken.NUMBER -> lector.nextString()
            JsonToken.BOOLEAN -> lector.nextBoolean().toString()
            JsonToken.NULL -> {
                lector.nextNull()
                ""
            }
            else -> {
                lector.skipValue()
                ""
            }
        }
    }

    private fun construirUrlApi(credenciales: CredencialesXtream, accion: String?): String {
        val base: String = AnalizadorCredenciales.normalizarServidor(credenciales.servidor)
        val usuarioEnc: String = codificar(credenciales.usuario)
        val passEnc: String = codificar(credenciales.contrasena)
        val sufijoAccion: String = if (accion != null) "&action=$accion" else ""
        return "$base/player_api.php?username=$usuarioEnc&password=$passEnc$sufijoAccion"
    }

    private fun abrirConexion(urlDestino: String, timeoutLecturaMs: Int): HttpURLConnection {
        return (URL(urlDestino).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_CONEXION_MS
            readTimeout = timeoutLecturaMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT_API)
            setRequestProperty("Accept", "application/json")
        }
    }

    private fun ejecutarGetTexto(
        urlDestino: String,
        timeoutLecturaMs: Int = TIMEOUT_LECTURA_MS
    ): String? {
        var conexion: HttpURLConnection? = null
        return try {
            conexion = abrirConexion(urlDestino, timeoutLecturaMs)
            if (conexion.responseCode !in 200..299) {
                return null
            }
            BufferedReader(InputStreamReader(conexion.inputStream, Charsets.UTF_8)).use { lector ->
                lector.readText()
            }
        } catch (_: Exception) {
            null
        } finally {
            conexion?.disconnect()
        }
    }

    private fun codificar(valor: String): String = URLEncoder.encode(valor, "UTF-8")
}
