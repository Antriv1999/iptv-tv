package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.CanalFavorito
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestorFavoritosTest {

    @Test
    fun serializaYDeserializaFormatoCompatibleConPcSinDuplicados() {
        val favoritos = listOf(
            CanalFavorito("20", "Liga 1 HD", "live", "ts", "liga1.es"),
            CanalFavorito("10", "Champions HD", "live", "ts", null),
            CanalFavorito("300", "Pelicula A", "movie", "mkv", null),
            CanalFavorito("99", "Serie Top", "series", "", null)
        )

        val json: String = GestorFavoritos.serializarJson(favoritos)
        val cargados: List<CanalFavorito> = GestorFavoritos.deserializarJson(json)

        assertEquals(4, cargados.size)
        assertEquals(listOf("Champions HD", "Liga 1 HD", "Pelicula A", "Serie Top"), cargados.map { it.nombre })
        assertEquals("liga1.es", cargados[1].epgChannelId)
        assertEquals("series", cargados[3].tipoStream)
    }

    @Test
    fun agregarEliminarYFiltrarFuncionanCorrectamente() {
        val inicial = listOf(CanalFavorito("1", "Canal Futbol", "live"))
        val conNuevo = GestorFavoritos.agregar(inicial, CanalFavorito("2", "Cine HD", "movie", "mp4"))

        assertEquals(2, conNuevo.size)
        assertTrue(GestorFavoritos.esFavorito(conNuevo, "movie", "2"))

        val filtrados = GestorFavoritos.filtrar(conNuevo, "futbol")
        assertEquals(1, filtrados.size)
        assertEquals("1", filtrados.first().streamId)

        val trasBorrar = GestorFavoritos.eliminar(conNuevo, "live", "1")
        assertFalse(GestorFavoritos.esFavorito(trasBorrar, "live", "1"))
        assertEquals(1, trasBorrar.size)
    }
}
