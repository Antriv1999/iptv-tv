package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.CredencialesXtream
import com.antriv.futboltv.modelo.TipoContenido
import java.net.URI
import java.net.URLDecoder

/**
 * Funciones puras de analisis de URLs m3u_plus, lectura de lineas credentials.ini
 * y construccion de URLs de reproduccion Xtream.
 */
object AnalizadorCredenciales {

    private val PATRON_M3U_RESPALDO: Regex =
        Regex("""(https?://[^/]+)/get\.php\?.*username=([^&]+).*password=([^&]+)""", RegexOption.IGNORE_CASE)

    /**
     * Extrae servidor, usuario y contrasena de una URL m3u o m3u_plus.
     *
     * @param url URL completa de lista m3u_plus (ej. http://host:port/get.php?username=u&password=p...).
     * @return CredencialesXtream validas o null si la URL no contiene los datos requeridos.
     */
    fun extraerDesdeUrlM3uPlus(url: String): CredencialesXtream? {
        val urlLimpia: String = url.trim()
        if (urlLimpia.isEmpty()) return null

        try {
            val uri = URI(urlLimpia)
            val esquema: String = uri.scheme?.lowercase() ?: ""
            val autoridad: String = uri.authority ?: ""
            val ruta: String = uri.path ?: ""
            val consulta: String = uri.rawQuery ?: ""

            if ((esquema == "http" || esquema == "https") &&
                autoridad.isNotBlank() &&
                ruta.contains("get.php", ignoreCase = true)
            ) {
                val parametros: Map<String, String> = parsearParametrosConsulta(consulta)
                val usuario: String = parametros["username"].orEmpty().trim()
                val contrasena: String = parametros["password"].orEmpty().trim()
                if (usuario.isNotEmpty() && contrasena.isNotEmpty()) {
                    return CredencialesXtream(
                        servidor = "$esquema://$autoridad".trimEnd('/'),
                        usuario = usuario,
                        contrasena = contrasena
                    )
                }
            }
        } catch (_: Exception) {
            // Continuar con respaldo por expresion regular
        }

        val coincidencia: MatchResult? = PATRON_M3U_RESPALDO.find(urlLimpia)
        if (coincidencia != null) {
            val servidor: String = coincidencia.groupValues[1].trim().trimEnd('/')
            val usuario: String = decodificarSeguro(coincidencia.groupValues[2]).trim()
            val contrasena: String = decodificarSeguro(coincidencia.groupValues[3]).trim()
            if (servidor.isNotEmpty() && usuario.isNotEmpty() && contrasena.isNotEmpty()) {
                return CredencialesXtream(servidor, usuario, contrasena)
            }
        }

        return null
    }

    /**
     * Parsea una entrada del archivo credentials.ini compatible con el cliente de PC.
     * Soporta tanto "manual|servidor|usuario|contrasena" como "m3u_plus|url".
     *
     * @param valorLinea Parte derecha de la entrada dentro de la seccion [Credentials].
     * @return CredencialesXtream o null si el formato no es valido.
     */
    fun parsearValorCredencialIni(valorLinea: String): CredencialesXtream? {
        val limpio: String = valorLinea.trim()
        if (limpio.startsWith("manual|")) {
            val partes: List<String> = limpio.split("|")
            if (partes.size >= 4) {
                val servidor: String = normalizarServidor(partes[1])
                val usuario: String = partes[2].trim()
                val contrasena: String = partes.drop(3).joinToString("|").trim()
                if (servidor.isNotEmpty() && usuario.isNotEmpty() && contrasena.isNotEmpty()) {
                    return CredencialesXtream(servidor, usuario, contrasena)
                }
            }
            return null
        }

        if (limpio.startsWith("m3u_plus|")) {
            val url: String = limpio.substringAfter("m3u_plus|").trim()
            return extraerDesdeUrlM3uPlus(url)
        }

        return null
    }

    /**
     * Extrae la primera credencial valida de un contenido completo estilo credentials.ini.
     *
     * @param contenidoIni Texto completo del fichero .ini.
     * @return Primera CredencialesXtream valida o null si no se encontro ninguna.
     */
    fun extraerPrimeraCredencialDeIni(contenidoIni: String): CredencialesXtream? {
        var dentroDeSeccion = false
        for (lineaCruda in contenidoIni.lineSequence()) {
            val linea: String = lineaCruda.trim()
            if (linea.isEmpty() || linea.startsWith("#") || linea.startsWith(";")) continue
            if (linea.startsWith("[") && linea.endsWith("]")) {
                dentroDeSeccion = linea.equals("[Credentials]", ignoreCase = true)
                continue
            }
            if (!dentroDeSeccion) continue

            val indiceIgual: Int = linea.indexOf('=')
            if (indiceIgual <= 0) continue
            val valor: String = linea.substring(indiceIgual + 1).trim()
            val credencial: CredencialesXtream? = parsearValorCredencialIni(valor)
            if (credencial != null) return credencial
        }
        return null
    }

    /**
     * Normaliza la URL base del servidor eliminando espacios y barras finales.
     *
     * @param servidorBruto Cadena introducida por el usuario.
     * @return URL base limpia.
     */
    fun normalizarServidor(servidorBruto: String): String {
        val limpio: String = servidorBruto.trim().trimEnd('/')
        if (limpio.isEmpty()) return ""
        return if (limpio.startsWith("http://", ignoreCase = true) ||
            limpio.startsWith("https://", ignoreCase = true)
        ) {
            limpio
        } else {
            "http://$limpio"
        }
    }

    /**
     * Construye la URL de reproduccion Xtream para un canal LIVE, pelicula o episodio.
     *
     * @param credenciales Credenciales activas de sesion.
     * @param tipo Tipo de contenido a reproducir.
     * @param idStream Identificador del stream o episodio.
     * @param extension Extension del archivo (en LIVE se sobrescribe segun usarHls).
     * @param usarHls Cuando es true y tipo es LIVE, usa extension .m3u8; si no, .ts.
     * @return URL completa lista para pasar a ExoPlayer.
     */
    fun construirUrlStream(
        credenciales: CredencialesXtream,
        tipo: TipoContenido,
        idStream: String,
        extension: String,
        usarHls: Boolean
    ): String {
        val base: String = normalizarServidor(credenciales.servidor)
        val segmento: String = when (tipo) {
            TipoContenido.LIVE -> "live"
            TipoContenido.PELICULA -> "movie"
            TipoContenido.SERIE -> "series"
        }
        val extFinal: String = when (tipo) {
            TipoContenido.LIVE -> if (usarHls) "m3u8" else "ts"
            TipoContenido.PELICULA, TipoContenido.SERIE -> extension.trim().ifBlank { "mp4" }
        }
        return "$base/$segmento/${credenciales.usuario}/${credenciales.contrasena}/${idStream.trim()}.$extFinal"
    }

    /**
     * Cambia entre .ts y .m3u8 solo en URLs de canales en directo (/live/).
     *
     * @param urlStream URL de reproduccion actual.
     * @param usarHls true para HLS (.m3u8), false para MPEG-TS (.ts).
     * @return URL transformada o la original si no es un canal LIVE.
     */
    fun aplicarFormatoLive(urlStream: String, usarHls: Boolean): String {
        if (!urlStream.contains("/live/")) return urlStream
        if (usarHls && urlStream.endsWith(".ts")) {
            return urlStream.dropLast(3) + ".m3u8"
        }
        if (!usarHls && urlStream.endsWith(".m3u8")) {
            return urlStream.dropLast(5) + ".ts"
        }
        return urlStream
    }

    private fun parsearParametrosConsulta(consultaCruda: String): Map<String, String> {
        if (consultaCruda.isBlank()) return emptyMap()
        val resultado: MutableMap<String, String> = mutableMapOf()
        for (par in consultaCruda.split("&")) {
            val indice: Int = par.indexOf('=')
            if (indice <= 0) continue
            val clave: String = decodificarSeguro(par.substring(0, indice)).lowercase()
            val valor: String = decodificarSeguro(par.substring(indice + 1))
            resultado[clave] = valor
        }
        return resultado
    }

    private fun decodificarSeguro(valor: String): String {
        return try {
            URLDecoder.decode(valor, "UTF-8")
        } catch (_: Exception) {
            valor
        }
    }
}
