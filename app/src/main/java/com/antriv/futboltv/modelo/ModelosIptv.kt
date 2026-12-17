package com.antriv.futboltv.modelo

/**
 * Credenciales de acceso a un servidor IPTV compatible con Xtream Codes.
 *
 * @property servidor URL base sin barra final (ej. http://servidor:8080).
 * @property usuario Nombre de usuario.
 * @property contrasena Clave de acceso.
 */
data class CredencialesXtream(
    val servidor: String,
    val usuario: String,
    val contrasena: String
)

/**
 * Tipos de contenido soportados por el reproductor.
 */
enum class TipoContenido {
    LIVE,
    PELICULA,
    SERIE
}

/**
 * Categoria devuelta por la API Xtream para LIVE, Peliculas o Series.
 *
 * @property id Identificador de categoria en el servidor.
 * @property nombre Nombre visible de la categoria.
 */
data class CategoriaIptv(
    val id: String,
    val nombre: String
)

/**
 * Elemento navegable dentro del catalogo (canal en directo, pelicula o serie).
 *
 * @property id Identificador de stream o serie.
 * @property nombre Nombre visible.
 * @property tipo Tipo de contenido (LIVE, PELICULA o SERIE).
 * @property extension Extension de contenedor (ts, m3u8, mp4, mkv...).
 * @property idCategoria Identificador de la categoria padre.
 * @property idEpg Identificador opcional de canal para consultar EPG.
 * @property urlPoster URL opcional del poster promocional (stream_icon o cover).
 */
data class ElementoCatalogo(
    val id: String,
    val nombre: String,
    val tipo: TipoContenido,
    val extension: String = "ts",
    val idCategoria: String = "",
    val idEpg: String? = null,
    val urlPoster: String? = null
)

/**
 * Episodio reproducible perteneciente a una serie.
 *
 * @property id Identificador del episodio en el servidor Xtream.
 * @property titulo Titulo visible del episodio.
 * @property temporada Numero de temporada.
 * @property numero Numero de episodio dentro de la temporada.
 * @property extension Extension del archivo de video (mp4, mkv...).
 */
data class EpisodioSerie(
    val id: String,
    val titulo: String,
    val temporada: Int,
    val numero: Int,
    val extension: String = "mp4"
)

/**
 * Canal, pelicula o serie completa guardado en Favoritos sin credenciales.
 * Retrocompatible con el formato favoritos.json del cliente de PC.
 *
 * @property streamId Identificador del stream o series_id.
 * @property nombre Nombre visible.
 * @property tipoStream Tipo ("live", "movie" o "series").
 * @property extension Extension por defecto del stream (vacia en series).
 * @property epgChannelId Identificador EPG opcional.
 */
data class CanalFavorito(
    val streamId: String,
    val nombre: String,
    val tipoStream: String,
    val extension: String = "ts",
    val epgChannelId: String? = null
) {
    /**
     * Devuelve la clave unica del favorito como par (tipo, id).
     *
     * @return Par normalizado para deduplicacion y busqueda.
     */
    fun clave(): Pair<String, String> = tipoStream.lowercase() to streamId.trim()
}

/**
 * Progreso de reproduccion guardado para una pelicula o episodio de serie.
 *
 * @property tipo Tipo de elemento ("movie" o "episode").
 * @property idContenido Identificador de pelicula o episodio.
 * @property idSerie Identificador de la serie padre (solo para episodios).
 * @property temporada Numero de temporada (solo para episodios).
 * @property numeroEpisodio Numero de episodio (solo para episodios).
 * @property posicionMs Posicion reproducida en milisegundos.
 * @property duracionMs Duracion total en milisegundos.
 * @property actualizadoEnMs Marca de tiempo epoch ms de la ultima actualizacion.
 */
data class ProgresoReproduccion(
    val tipo: String,
    val idContenido: String,
    val idSerie: String? = null,
    val temporada: Int = 0,
    val numeroEpisodio: Int = 0,
    val posicionMs: Long = 0L,
    val duracionMs: Long = 0L,
    val actualizadoEnMs: Long = 0L
) {
    companion object {
        const val UMBRAL_COMPLETADO_PORCENTAJE: Int = 90
        const val MINIMO_REANUDABLE_MS: Long = 10_000L
    }

    /**
     * Clave unica del progreso en almacenamiento ("movie:123" o "episode:456").
     *
     * @return Clave de mapa normalizada.
     */
    fun clave(): String = "${tipo.lowercase()}:${idContenido.trim()}"

    /**
     * Porcentaje reproducido en rango 0..100.
     *
     * @return Entero de 0 a 100.
     */
    fun porcentaje(): Int {
        if (duracionMs <= 0L) return 0
        return ((posicionMs * 100L) / duracionMs).toInt().coerceIn(0, 100)
    }

    /**
     * Indica si el contenido se considera terminado (>= 90%).
     *
     * @return true si supero el umbral de completado.
     */
    fun estaCompletado(): Boolean = porcentaje() >= UMBRAL_COMPLETADO_PORCENTAJE

    /**
     * Indica si merece la pena reanudar en posicionMs al abrir el reproductor.
     *
     * @return true si lleva al menos 10 segundos y no ha terminado.
     */
    fun esReanudable(): Boolean = posicionMs >= MINIMO_REANUDABLE_MS && !estaCompletado()
}

/**
 * Programa actual devuelto por el endpoint ligero get_short_epg de Xtream.
 *
 * @property titulo Titulo decodificado del programa o partido en emision.
 * @property inicio Hora o marca de inicio legible.
 * @property fin Hora o marca de fin legible.
 */
data class ProgramaEpgCorto(
    val titulo: String,
    val inicio: String,
    val fin: String
)

/**
 * Informacion basica de la cuenta devuelta tras autenticar en Xtream.
 *
 * @property estado Estado de la cuenta (ej. Active).
 * @property fechaExpiracion Marca de tiempo unix de expiracion o cadena vacia.
 * @property conexionesActivas Numero de conexiones activas reportadas.
 * @property conexionesMaximas Limite maximo de conexiones reportado.
 */
data class InfoCuentaXtream(
    val estado: String,
    val fechaExpiracion: String,
    val conexionesActivas: String,
    val conexionesMaximas: String
)
