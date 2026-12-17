package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.ProgresoReproduccion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestorProgresoTest {

    @Test
    fun calculaPorcentajeCompletadoYReanudable() {
        val enCurso = ProgresoReproduccion(
            tipo = "movie",
            idContenido = "500",
            posicionMs = 1_500_000L,
            duracionMs = 3_000_000L,
            actualizadoEnMs = 1000L
        )
        assertEquals(50, enCurso.porcentaje())
        assertFalse(enCurso.estaCompletado())
        assertTrue(enCurso.esReanudable())
        assertEquals("25:00 / 50:00", GestorProgreso.formatearEstadoCorto(enCurso))

        val visto = enCurso.copy(posicionMs = 2_800_000L)
        assertEquals(93, visto.porcentaje())
        assertTrue(visto.estaCompletado())
        assertFalse(visto.esReanudable())
        assertEquals("Visto", GestorProgreso.formatearEstadoCorto(visto))
    }

    @Test
    fun serializaDeserializaYObtieneUltimoEpisodioDeSerie() {
        val ep1 = ProgresoReproduccion(
            tipo = "episode",
            idContenido = "101",
            idSerie = "55",
            temporada = 1,
            numeroEpisodio = 1,
            posicionMs = 2_600_000L,
            duracionMs = 2_700_000L,
            actualizadoEnMs = 100L
        )
        val ep2 = ProgresoReproduccion(
            tipo = "episode",
            idContenido = "102",
            idSerie = "55",
            temporada = 1,
            numeroEpisodio = 2,
            posicionMs = 900_000L,
            duracionMs = 2_700_000L,
            actualizadoEnMs = 200L
        )

        var mapa: Map<String, ProgresoReproduccion> = emptyMap()
        mapa = GestorProgreso.registrar(mapa, ep1)
        mapa = GestorProgreso.registrar(mapa, ep2)

        val json: String = GestorProgreso.serializarJson(mapa)
        val restaurado: Map<String, ProgresoReproduccion> = GestorProgreso.deserializarJson(json)

        assertEquals(2, restaurado.size)
        val ultimo = GestorProgreso.obtenerUltimoEpisodioDeSerie(restaurado, "55")
        assertNotNull(ultimo)
        assertEquals("102", ultimo?.idContenido)
        assertEquals(1, ultimo?.temporada)
        assertEquals(2, ultimo?.numeroEpisodio)
    }
}
