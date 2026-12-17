package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.ElementoCatalogo
import com.antriv.futboltv.modelo.TipoContenido
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FiltradorCatalogoTest {

    private fun crearCatalogoPrueba(): List<ElementoCatalogo> = listOf(
        ElementoCatalogo("1", "Zorro", TipoContenido.PELICULA),
        ElementoCatalogo("2", "Avatar: El sentido del agua", TipoContenido.PELICULA),
        ElementoCatalogo("3", "El Padrino II", TipoContenido.PELICULA),
        ElementoCatalogo("4", "Aladdin", TipoContenido.PELICULA),
        ElementoCatalogo("5", "matrix reloaded", TipoContenido.PELICULA)
    )

    @Test
    fun ordenaAlfabeticamenteIgnorandoMayusculas() {
        val ordenadas = FiltradorCatalogo.ordenarAlfabeticamente(crearCatalogoPrueba())
        assertEquals(
            listOf("Aladdin", "Avatar: El sentido del agua", "El Padrino II", "matrix reloaded", "Zorro"),
            ordenadas.map { it.nombre }
        )
    }

    @Test
    fun filtraConVariasPalabrasInsensibleAMayusculas() {
        val ordenadas = FiltradorCatalogo.ordenarAlfabeticamente(crearCatalogoPrueba())

        val resPadrino = FiltradorCatalogo.filtrarPorTexto(ordenadas, "padrino ii")
        assertEquals(listOf("El Padrino II"), resPadrino.map { it.nombre })

        val resAvatar = FiltradorCatalogo.filtrarPorTexto(ordenadas, "AGUA avatar")
        assertEquals(listOf("Avatar: El sentido del agua"), resAvatar.map { it.nombre })

        val resVacio = FiltradorCatalogo.filtrarPorTexto(ordenadas, "   ")
        assertEquals(5, resVacio.size)
    }

    @Test
    fun limpiaUrlsDePosterValidasEInvalidas() {
        assertEquals(
            "https://img.test/poster.jpg",
            FiltradorCatalogo.limpiarUrlPoster("  https://img.test/poster.jpg  ")
        )
        assertNull(FiltradorCatalogo.limpiarUrlPoster(""))
        assertNull(FiltradorCatalogo.limpiarUrlPoster("null"))
        assertNull(FiltradorCatalogo.limpiarUrlPoster("false"))
        assertNull(FiltradorCatalogo.limpiarUrlPoster("/ruta/relativa.jpg"))
    }

    @Test
    fun filtraIdiomaEspanolYSaltaPorLetra() {
        val conEtiquetas = listOf(
            ElementoCatalogo("1", "ES | El Padrino", TipoContenido.PELICULA),
            ElementoCatalogo("2", "EN | Inception", TipoContenido.PELICULA),
            ElementoCatalogo("3", "[ESP] Matrix", TipoContenido.PELICULA),
            ElementoCatalogo("4", "FR | Amelie", TipoContenido.PELICULA)
        )
        val soloEs = FiltradorCatalogo.filtrarSoloEspanol(conEtiquetas)
        assertEquals(listOf("1", "3"), soloEs.map { it.id })

        val ordenadas = FiltradorCatalogo.ordenarAlfabeticamente(
            listOf(
                ElementoCatalogo("1", "1917", TipoContenido.PELICULA),
                ElementoCatalogo("2", "Avatar", TipoContenido.PELICULA),
                ElementoCatalogo("3", "Matrix", TipoContenido.PELICULA),
                ElementoCatalogo("4", "Zorro", TipoContenido.PELICULA)
            )
        )
        assertEquals(0, FiltradorCatalogo.obtenerIndiceParaLetra(ordenadas, "#"))
        assertEquals(1, FiltradorCatalogo.obtenerIndiceParaLetra(ordenadas, "A"))
        assertEquals(2, FiltradorCatalogo.obtenerIndiceParaLetra(ordenadas, "M"))
        assertEquals(-1, FiltradorCatalogo.obtenerIndiceParaLetra(ordenadas, "Q"))
    }
}
