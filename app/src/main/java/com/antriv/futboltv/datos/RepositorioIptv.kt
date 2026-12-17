package com.antriv.futboltv.datos

import android.content.Context
import android.content.SharedPreferences
import com.antriv.futboltv.dominio.AnalizadorCredenciales
import com.antriv.futboltv.dominio.GestorFavoritos
import com.antriv.futboltv.dominio.GestorProgreso
import com.antriv.futboltv.modelo.CanalFavorito
import com.antriv.futboltv.modelo.CredencialesXtream
import com.antriv.futboltv.modelo.ProgresoReproduccion
import java.io.File

/**
 * Persistencia privada local de credenciales, preferencia HLS y favoritos.json,
 * con soporte de importacion puntual desde archivos depositados por el usuario via ADB.
 *
 * @property contexto Contexto de aplicacion.
 */
class RepositorioIptv(private val contexto: Context) {

    companion object {
        private const val ARCHIVO_PREFERENCIAS: String = "preferencias_futbol_tv"
        private const val CLAVE_SERVIDOR: String = "xtream_servidor"
        private const val CLAVE_USUARIO: String = "xtream_usuario"
        private const val CLAVE_CONTRASENA: String = "xtream_contrasena"
        private const val CLAVE_USAR_HLS: String = "playback_usar_hls"

        private const val NOMBRE_FAVORITOS: String = "favoritos.json"
        private const val NOMBRE_PROGRESO: String = "progreso.json"
        private const val NOMBRE_IMPORT_CREDENCIALES: String = "import_sesion.ini"
        private const val NOMBRE_IMPORT_FAVORITOS: String = "import_favoritos.json"
    }

    private val preferencias: SharedPreferences =
        contexto.applicationContext.getSharedPreferences(ARCHIVO_PREFERENCIAS, Context.MODE_PRIVATE)

    /**
     * Procesa e importa archivos depositados por el usuario en la carpeta externa privada
     * de la app via script local ADB, borrando inmediatamente el archivo de credenciales temporal.
     *
     * @return Par (credencialesImportadas, favoritosImportados).
     */
    fun importarArchivosPendientesSiExisten(): Pair<Boolean, Boolean> {
        val dirExterno: File = contexto.getExternalFilesDir(null) ?: return (false to false)
        var credencialesImportadas = false
        var favoritosImportados = false

        val ficheroCreds = File(dirExterno, NOMBRE_IMPORT_CREDENCIALES)
        if (ficheroCreds.isFile) {
            try {
                val texto: String = ficheroCreds.readText(Charsets.UTF_8)
                val extraida: CredencialesXtream? =
                    AnalizadorCredenciales.extraerPrimeraCredencialDeIni(texto)
                        ?: AnalizadorCredenciales.extraerDesdeUrlM3uPlus(texto)
                if (extraida != null) {
                    guardarCredenciales(extraida)
                    credencialesImportadas = true
                }
            } catch (_: Exception) {
                // Ignorar error de lectura y limpiar archivo temporal igualmente
            } finally {
                ficheroCreds.delete()
            }
        }

        val ficheroFavs = File(dirExterno, NOMBRE_IMPORT_FAVORITOS)
        if (ficheroFavs.isFile) {
            try {
                val textoFavs: String = ficheroFavs.readText(Charsets.UTF_8)
                val importados: List<CanalFavorito> = GestorFavoritos.deserializarJson(textoFavs)
                if (importados.isNotEmpty()) {
                    var fusionados: List<CanalFavorito> = cargarFavoritos()
                    for (fav in importados) {
                        fusionados = GestorFavoritos.agregar(fusionados, fav)
                    }
                    guardarFavoritos(fusionados)
                    favoritosImportados = true
                }
            } catch (_: Exception) {
                // Continuar sin bloquear arranque
            } finally {
                ficheroFavs.delete()
            }
        }

        return credencialesImportadas to favoritosImportados
    }

    /**
     * Lee las credenciales guardadas en preferencias privadas.
     *
     * @return CredencialesXtream o null si todavia no se ha configurado sesion.
     */
    fun cargarCredenciales(): CredencialesXtream? {
        val servidor: String = preferencias.getString(CLAVE_SERVIDOR, "")?.trim().orEmpty()
        val usuario: String = preferencias.getString(CLAVE_USUARIO, "")?.trim().orEmpty()
        val contrasena: String = preferencias.getString(CLAVE_CONTRASENA, "")?.trim().orEmpty()
        if (servidor.isEmpty() || usuario.isEmpty() || contrasena.isEmpty()) {
            return null
        }
        return CredencialesXtream(servidor, usuario, contrasena)
    }

    /**
     * Guarda las credenciales en almacenamiento privado de la aplicacion.
     *
     * @param credenciales Credenciales validas a almacenar.
     */
    fun guardarCredenciales(credenciales: CredencialesXtream) {
        preferencias.edit()
            .putString(CLAVE_SERVIDOR, AnalizadorCredenciales.normalizarServidor(credenciales.servidor))
            .putString(CLAVE_USUARIO, credenciales.usuario.trim())
            .putString(CLAVE_CONTRASENA, credenciales.contrasena.trim())
            .apply()
    }

    /**
     * Borra las credenciales guardadas para cerrar sesion.
     */
    fun borrarCredenciales() {
        preferencias.edit()
            .remove(CLAVE_SERVIDOR)
            .remove(CLAVE_USUARIO)
            .remove(CLAVE_CONTRASENA)
            .apply()
    }

    /**
     * Lee si el usuario prefiere formato HLS (.m3u8) para canales en directo.
     *
     * @return true para .m3u8 (activado por defecto para mayor estabilidad), false para .ts.
     */
    fun obtenerUsarHls(): Boolean = preferencias.getBoolean(CLAVE_USAR_HLS, true)

    /**
     * Guarda la preferencia de formato LIVE (HLS vs MPEG-TS).
     *
     * @param usarHls true para HLS (.m3u8), false para .ts.
     */
    fun guardarUsarHls(usarHls: Boolean) {
        preferencias.edit().putBoolean(CLAVE_USAR_HLS, usarHls).apply()
    }

    /**
     * Carga la lista de favoritos desde el fichero privado favoritos.json.
     *
     * @return Lista ordenada de CanalFavorito.
     */
    fun cargarFavoritos(): List<CanalFavorito> {
        val archivo = File(contexto.filesDir, NOMBRE_FAVORITOS)
        if (!archivo.isFile) return emptyList()
        return try {
            GestorFavoritos.deserializarJson(archivo.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Persiste la lista de favoritos en favoritos.json sin credenciales.
     *
     * @param favoritos Lista actualizada de favoritos.
     */
    fun guardarFavoritos(favoritos: List<CanalFavorito>) {
        val archivo = File(contexto.filesDir, NOMBRE_FAVORITOS)
        archivo.writeText(GestorFavoritos.serializarJson(favoritos), Charsets.UTF_8)
    }

    /**
     * Carga el mapa de progreso de peliculas y episodios desde progreso.json.
     *
     * @return Mapa indexado por clave ("movie:id" o "episode:id").
     */
    fun cargarProgreso(): Map<String, ProgresoReproduccion> {
        val archivo = File(contexto.filesDir, NOMBRE_PROGRESO)
        if (!archivo.isFile) return emptyMap()
        return try {
            GestorProgreso.deserializarJson(archivo.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Guarda el mapa completo de progreso de forma atomica mediante fichero temporal.
     *
     * @param progresos Mapa actualizado de progresos.
     */
    fun guardarProgreso(progresos: Map<String, ProgresoReproduccion>) {
        val destino = File(contexto.filesDir, NOMBRE_PROGRESO)
        val temporal = File(contexto.filesDir, "$NOMBRE_PROGRESO.tmp")
        try {
            temporal.writeText(GestorProgreso.serializarJson(progresos), Charsets.UTF_8)
            if (!temporal.renameTo(destino)) {
                destino.writeText(GestorProgreso.serializarJson(progresos), Charsets.UTF_8)
                temporal.delete()
            }
        } catch (_: Exception) {
            temporal.delete()
        }
    }

    /**
     * Registra o actualiza un unico registro de progreso y lo persiste.
     *
     * @param progreso Registro a guardar.
     */
    fun registrarProgreso(progreso: ProgresoReproduccion) {
        val actual: Map<String, ProgresoReproduccion> = cargarProgreso()
        guardarProgreso(GestorProgreso.registrar(actual, progreso))
    }

    /**
     * Elimina el progreso guardado de una pelicula o episodio concreto.
     *
     * @param tipo "movie" o "episode".
     * @param idContenido Identificador a limpiar.
     */
    fun eliminarProgreso(tipo: String, idContenido: String) {
        val actual: Map<String, ProgresoReproduccion> = cargarProgreso()
        guardarProgreso(GestorProgreso.eliminar(actual, tipo, idContenido))
    }
}
