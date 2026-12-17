package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.ElementoCatalogo
import java.text.Normalizer

/**
 * Utilidades puras de ordenacion alfabetica, filtro rapido de idioma espanol,
 * salto rapido por letra (A-Z) y busqueda insensible a tildes y mayusculas.
 */
object FiltradorCatalogo {

    private val PATRON_DIACRITICOS: Regex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val PATRON_ESPACIOS: Regex = Regex("\\s+")

    // Etiquetas habituales de idioma espanol en listas Xtream (ej. "ES | ...", "[ESP]", "(Castellano)")
    private val PATRON_ETIQUETA_ESPANOL: Regex = Regex(
        """(^|[\s\[\(\|\-:_])(es|esp|spa|spain|cast|castellano|espanol|lat|latino)($|[\s\]\)\|\-:_])""",
        RegexOption.IGNORE_CASE
    )

    // Prefijos habituales de otros idiomas cuando un servidor no etiqueta los titulos en espanol
    private val PATRON_PREFIJO_EXTRANJERO: Regex = Regex(
        """^\s*[\[\(]?\s*(en|eng|uk|us|usa|fr|fre|de|ger|it|ita|pt|por|br|ar|ara|tr|tur|nl|pl|ro|ru|in|hi|al|gr|se|no|dk)\s*[\]\)\|:\-]""",
        RegexOption.IGNORE_CASE
    )

    val LETRAS_INDICE_AZ: List<String> = listOf("#") + ('A'..'Z').map { it.toString() }

    /**
     * Normaliza un texto pasando a minusculas y eliminando signos diacriticos.
     *
     * @param texto Cadena original.
     * @return Cadena normalizada lista para comparar y ordenar.
     */
    fun normalizarTexto(texto: String): String {
        val descompuesto: String = Normalizer.normalize(texto.trim(), Normalizer.Form.NFD)
        return PATRON_DIACRITICOS.replace(descompuesto, "").lowercase()
    }

    /**
     * Ordena una lista de elementos alfabeticamente (A-Z) ignorando tildes y mayusculas.
     *
     * @param elementos Lista de peliculas o series.
     * @return Nueva lista ordenada alfabeticamente.
     */
    fun ordenarAlfabeticamente(elementos: List<ElementoCatalogo>): List<ElementoCatalogo> {
        return elementos.sortedBy { normalizarTexto(it.nombre) }
    }

    /**
     * Aplica filtro rapido de idioma espanol adaptandose al convenio de nombres del servidor:
     * - Si el catalogo usa etiquetas explicitas de espanol (ES, ESP, SPA, CAST, LAT...), devuelve solo esos.
     * - Si no usa etiquetas de espanol, descarta titulos con prefijo explicito de otro idioma (EN, FR, DE...).
     *
     * @param elementos Catalogo completo.
     * @return Sublista filtrada a titulos en espanol.
     */
    fun filtrarSoloEspanol(elementos: List<ElementoCatalogo>): List<ElementoCatalogo> {
        if (elementos.isEmpty()) return emptyList()

        val conEtiquetaEspanol: List<ElementoCatalogo> = elementos.filter { el ->
            PATRON_ETIQUETA_ESPANOL.containsMatchIn(normalizarTexto(el.nombre))
        }
        if (conEtiquetaEspanol.isNotEmpty()) {
            return conEtiquetaEspanol
        }

        return elementos.filter { el ->
            !PATRON_PREFIJO_EXTRANJERO.containsMatchIn(normalizarTexto(el.nombre))
        }
    }

    /**
     * Filtra elementos cuyo titulo contenga todas las palabras de la consulta,
     * ignorando tildes y mayusculas.
     *
     * @param elementos Catalogo ya ordenado.
     * @param consulta Texto introducido por el usuario en el buscador.
     * @return Sublista coincidente preservando el orden alfabetico.
     */
    fun filtrarPorTexto(
        elementos: List<ElementoCatalogo>,
        consulta: String
    ): List<ElementoCatalogo> {
        val consultaNormalizada: String = normalizarTexto(consulta)
        if (consultaNormalizada.isEmpty()) return elementos

        val palabras: List<String> = consultaNormalizada
            .split(PATRON_ESPACIOS)
            .filter { it.isNotEmpty() }

        if (palabras.isEmpty()) return elementos

        return elementos.filter { elemento ->
            val tituloNormalizado: String = normalizarTexto(elemento.nombre)
            palabras.all { palabra -> tituloNormalizado.contains(palabra) }
        }
    }

    /**
     * Localiza el primer indice de la lista ordenada A-Z cuyo titulo comienza por la letra dada.
     *
     * @param elementos Lista ordenada alfabeticamente.
     * @param letra Letra "A".."Z" o "#" para digitos y simbolos.
     * @return Indice de la primera coincidencia, o -1 si no existe ninguno con esa inicial.
     */
    fun obtenerIndiceParaLetra(elementos: List<ElementoCatalogo>, letra: String): Int {
        if (elementos.isEmpty()) return -1
        val objetivo: String = letra.trim().uppercase()
        if (objetivo == "#") {
            return elementos.indexOfFirst { el ->
                val primero: Char = normalizarTexto(el.nombre).firstOrNull() ?: return@indexOfFirst false
                primero !in 'a'..'z'
            }
        }
        val caracterObjetivo: Char = objetivo.lowercase().firstOrNull() ?: return -1
        return elementos.indexOfFirst { el ->
            normalizarTexto(el.nombre).firstOrNull() == caracterObjetivo
        }
    }

    /**
     * Limpia una URL de poster procedente de Xtream descartando valores vacios o invalidos.
     *
     * @param urlCruda Valor devuelto en stream_icon o cover.
     * @return URL valida que empieza por http:// o https://, o null si no aplica.
     */
    fun limpiarUrlPoster(urlCruda: String?): String? {
        val limpia: String = urlCruda?.trim().orEmpty()
        if (limpia.isEmpty() || limpia.equals("null", ignoreCase = true) || limpia.equals("false", ignoreCase = true)) {
            return null
        }
        return if (limpia.startsWith("http://", ignoreCase = true) ||
            limpia.startsWith("https://", ignoreCase = true)
        ) {
            limpia
        } else {
            null
        }
    }
}
