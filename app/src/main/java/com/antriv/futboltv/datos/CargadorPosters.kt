package com.antriv.futboltv.datos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Cargador ligero de posters verticales (2:3) con cache acotada en RAM (LruCache),
 * cache en disco y redimensionado RGB_565 para evitar picos de memoria en catalogos grandes.
 *
 * @property contexto Contexto de aplicacion para acceder a cacheDir.
 */
class CargadorPosters(contexto: Context) {

    companion object {
        private const val LIMITE_CACHE_RAM_KB: Int = 12 * 1024 // 12 MB maximo en RAM
        private const val ANCHO_OBJETIVO_PX: Int = 200
        private const val ALTO_OBJETIVO_PX: Int = 300
        private const val TIMEOUT_MS: Int = 8_000
        private const val MAX_DESCARGAS_SIMULTANEAS: Int = 4
        private const val MAX_ARCHIVOS_DISCO: Int = 350
    }

    private val carpetaCacheDisco: File = File(contexto.cacheDir, "posters").apply { mkdirs() }
    private val semaforoRed: Semaphore = Semaphore(MAX_DESCARGAS_SIMULTANEAS)

    private val cacheMemoria: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(LIMITE_CACHE_RAM_KB) {
        override fun sizeOf(clave: String, bitmap: Bitmap): Int {
            return (bitmap.byteCount / 1024).coerceAtLeast(1)
        }
    }

    /**
     * Consulta instantanea en RAM sin tocar disco ni red.
     *
     * @param url URL del poster.
     * @return Bitmap en memoria si existe, o null.
     */
    fun obtenerDeMemoria(url: String): Bitmap? = cacheMemoria.get(url)

    /**
     * Obtiene un poster desde RAM, disco o red con downsampling automatico a 200x300 RGB_565.
     *
     * @param url URL HTTP/HTTPS del poster promocional.
     * @return Bitmap optimizado o null si no se pudo descargar o decodificar.
     */
    suspend fun cargarPoster(url: String): Bitmap? {
        cacheMemoria.get(url)?.let { return it }

        return withContext(Dispatchers.IO) {
            val archivoDisco: File = archivoParaUrl(url)
            if (archivoDisco.isFile && archivoDisco.length() > 0L) {
                val desdeDisco: Bitmap? = decodificarReducido(archivoDisco.readBytes())
                if (desdeDisco != null) {
                    cacheMemoria.put(url, desdeDisco)
                    return@withContext desdeDisco
                }
                archivoDisco.delete()
            }

            semaforoRed.withPermit {
                cacheMemoria.get(url)?.let { return@withPermit it }
                val bytes: ByteArray = descargarBytes(url) ?: return@withPermit null
                val bitmap: Bitmap = decodificarReducido(bytes) ?: return@withPermit null

                cacheMemoria.put(url, bitmap)
                guardarEnDiscoSeguro(archivoDisco, bytes)
                bitmap
            }
        }
    }

    /**
     * Libera la cache en memoria cuando el sistema solicita reducir RAM.
     */
    fun limpiarMemoria() {
        cacheMemoria.evictAll()
    }

    private fun descargarBytes(urlDestino: String): ByteArray? {
        var conexion: HttpURLConnection? = null
        return try {
            conexion = (URL(urlDestino).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", ClienteXtream.USER_AGENT_API)
            }
            if (conexion.responseCode !in 200..299) return null
            conexion.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } finally {
            conexion?.disconnect()
        }
    }

    private fun decodificarReducido(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        return try {
            val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, limites)
            if (limites.outWidth <= 0 || limites.outHeight <= 0) return null

            val opciones = BitmapFactory.Options().apply {
                inSampleSize = calcularFactorMuestreo(limites.outWidth, limites.outHeight)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opciones)
        } catch (_: OutOfMemoryError) {
            cacheMemoria.evictAll()
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun calcularFactorMuestreo(anchoReal: Int, altoReal: Int): Int {
        var factor = 1
        while ((anchoReal / (factor * 2)) >= ANCHO_OBJETIVO_PX &&
            (altoReal / (factor * 2)) >= ALTO_OBJETIVO_PX
        ) {
            factor *= 2
        }
        return factor
    }

    private fun archivoParaUrl(url: String): File {
        val digest: ByteArray = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val nombreHex: String = digest.take(12).joinToString("") { "%02x".format(it) }
        return File(carpetaCacheDisco, "$nombreHex.img")
    }

    private fun guardarEnDiscoSeguro(archivo: File, bytes: ByteArray) {
        try {
            val existentes: Array<File>? = carpetaCacheDisco.listFiles()
            if (existentes != null && existentes.size > MAX_ARCHIVOS_DISCO) {
                existentes.sortedBy { it.lastModified() }
                    .take(existentes.size - MAX_ARCHIVOS_DISCO + 40)
                    .forEach { it.delete() }
            }
            archivo.writeBytes(bytes)
        } catch (_: Exception) {
            // No bloquear visualizacion si falla escritura en cache
        }
    }
}
