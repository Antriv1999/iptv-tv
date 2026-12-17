package com.antriv.futboltv.dominio

import com.antriv.futboltv.modelo.CredencialesXtream
import com.antriv.futboltv.modelo.TipoContenido
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AnalizadorCredencialesTest {

    @Test
    fun extraeCredencialesDeUrlM3uPlusConCaracteresEspeciales() {
        val url = "http://ejemplo.tv:8080/get.php?username=user_1&password=ab%2512&type=m3u_plus&output=ts"
        val cred = AnalizadorCredenciales.extraerDesdeUrlM3uPlus(url)

        assertNotNull(cred)
        assertEquals("http://ejemplo.tv:8080", cred?.servidor)
        assertEquals("user_1", cred?.usuario)
        assertEquals("ab%12", cred?.contrasena)
    }

    @Test
    fun devuelveNullParaUrlInvalida() {
        assertNull(AnalizadorCredenciales.extraerDesdeUrlM3uPlus("https://ejemplo.com/lista.m3u"))
        assertNull(AnalizadorCredenciales.extraerDesdeUrlM3uPlus(""))
    }

    @Test
    fun parseaCredentialsIniFormatoManualYM3uPlus() {
        val iniManual = """
            [Credentials]
            casa = manual|http://servidor.local:8080/|miuser|mipass|extra
        """.trimIndent()
        val credManual = AnalizadorCredenciales.extraerPrimeraCredencialDeIni(iniManual)
        assertEquals(CredencialesXtream("http://servidor.local:8080", "miuser", "mipass|extra"), credManual)

        val iniM3u = """
            [Credentials]
            lista = m3u_plus|https://tv.test/get.php?username=ana&password=1234&type=m3u_plus
        """.trimIndent()
        val credM3u = AnalizadorCredenciales.extraerPrimeraCredencialDeIni(iniM3u)
        assertEquals(CredencialesXtream("https://tv.test", "ana", "1234"), credM3u)
    }

    @Test
    fun construyeUrlsCorrectasParaLivePeliculaYSerie() {
        val cred = CredencialesXtream("http://tv.test:8080/", "u1", "p1")

        assertEquals(
            "http://tv.test:8080/live/u1/p1/55.m3u8",
            AnalizadorCredenciales.construirUrlStream(cred, TipoContenido.LIVE, "55", "ts", usarHls = true)
        )
        assertEquals(
            "http://tv.test:8080/live/u1/p1/55.ts",
            AnalizadorCredenciales.construirUrlStream(cred, TipoContenido.LIVE, "55", "ts", usarHls = false)
        )
        assertEquals(
            "http://tv.test:8080/movie/u1/p1/901.mkv",
            AnalizadorCredenciales.construirUrlStream(cred, TipoContenido.PELICULA, "901", "mkv", usarHls = true)
        )
        assertEquals(
            "http://tv.test:8080/series/u1/p1/777.mp4",
            AnalizadorCredenciales.construirUrlStream(cred, TipoContenido.SERIE, "777", "mp4", usarHls = false)
        )
    }

    @Test
    fun alternaFormatoSoloEnUrlsLive() {
        assertEquals(
            "http://tv.test/live/u/p/10.m3u8",
            AnalizadorCredenciales.aplicarFormatoLive("http://tv.test/live/u/p/10.ts", usarHls = true)
        )
        assertEquals(
            "http://tv.test/live/u/p/10.ts",
            AnalizadorCredenciales.aplicarFormatoLive("http://tv.test/live/u/p/10.m3u8", usarHls = false)
        )
        assertEquals(
            "http://tv.test/movie/u/p/10.mp4",
            AnalizadorCredenciales.aplicarFormatoLive("http://tv.test/movie/u/p/10.mp4", usarHls = true)
        )
    }
}
