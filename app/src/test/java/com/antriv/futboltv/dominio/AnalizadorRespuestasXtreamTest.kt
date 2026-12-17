package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.TipoContenido
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class AnalizadorRespuestasXtreamTest {

    @Test
    fun parseaLoginValidoEInvalido() {
        val okJson = """{"user_info":{"auth":1,"status":"Active","exp_date":"1800000000","active_cons":"0","max_connections":"2"}}"""
        val info = AnalizadorRespuestasXtream.parsearInfoLogin(okJson)
        assertNotNull(info)
        assertEquals("Active", info?.estado)
        assertEquals("2", info?.conexionesMaximas)

        val failJson = """{"user_info":{"auth":0}}"""
        assertNull(AnalizadorRespuestasXtream.parsearInfoLogin(failJson))
    }

    @Test
    fun parseaCategoriasElementosYEpisodiosOrdenados() {
        val cats = AnalizadorRespuestasXtream.parsearCategorias(
            """[{"category_id":"5","category_name":"Deportes"},{"category_id":"9","category_name":"Cine"}]"""
        )
        assertEquals(2, cats.size)
        assertEquals("Deportes", cats[0].nombre)

        val canales = AnalizadorRespuestasXtream.parsearElementos(
            """[{"stream_id":101,"name":"Deporte 1","category_id":"5","epg_channel_id":"dep1.es"}]""",
            TipoContenido.LIVE
        )
        assertEquals(1, canales.size)
        assertEquals("101", canales[0].id)
        assertEquals("dep1.es", canales[0].idEpg)

        val peliculas = AnalizadorRespuestasXtream.parsearElementos(
            """[{"stream_id":501,"name":"Matrix","container_extension":"mkv","stream_icon":"https://img.test/matrix.jpg"}]""",
            TipoContenido.PELICULA
        )
        assertEquals("https://img.test/matrix.jpg", peliculas[0].urlPoster)

        val series = AnalizadorRespuestasXtream.parsearElementos(
            """[{"series_id":801,"name":"Breaking Bad","cover":"https://img.test/bb.jpg"}]""",
            TipoContenido.SERIE
        )
        assertEquals("https://img.test/bb.jpg", series[0].urlPoster)

        val episodios = AnalizadorRespuestasXtream.parsearEpisodiosSerie(
            """{"episodes":{"2":[{"id":"201","episode_num":1,"title":"Cap 2x01","container_extension":"mkv"}],"1":[{"id":"102","episode_num":2,"title":"Cap 1x02","container_extension":"mp4"},{"id":"101","episode_num":1,"title":"Cap 1x01","container_extension":"mp4"}]}}"""
        )
        assertEquals(listOf("101", "102", "201"), episodios.map { it.id })
    }

    @Test
    fun decodificaTituloBase64DeEpgCorto() {
        val tituloB64 = Base64.getEncoder().encodeToString("Partido Final".toByteArray(Charsets.UTF_8))
        val jsonEpg = """{"epg_listings":[{"title":"$tituloB64","start":"2026-12-16 21:00:00","end":"2026-12-16 22:45:00"}]}"""
        val programa = AnalizadorRespuestasXtream.parsearEpgCorto(jsonEpg)

        assertNotNull(programa)
        assertEquals("Partido Final", programa?.titulo)
        assertEquals("21:00", programa?.inicio)
        assertEquals("22:45", programa?.fin)
    }
}
