package br.cacheta.rede

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SseTest {

    @Test
    fun primeiroEventoTrazAsMensagensEmOrdem() {
        val dados = """{"path":"/","data":{"-Nb":"segunda","-Na":"primeira"}}"""
        assertEquals(listOf("-Na" to "primeira", "-Nb" to "segunda"), Sse.mensagens("put", dados))
    }

    @Test
    fun mensagemNovaChegaComOCaminho() {
        val dados = """{"path":"/-Nc","data":"ola|com barra e acento: áé"}"""
        assertEquals(listOf("-Nc" to "ola|com barra e acento: áé"), Sse.mensagens("put", dados))
    }

    @Test
    fun apagarOuVazioNaoEntrega() {
        assertTrue(Sse.mensagens("put", """{"path":"/-Nc","data":null}""").isEmpty())
        assertTrue(Sse.mensagens("put", """{"path":"/","data":null}""").isEmpty())
        assertTrue(Sse.mensagens("keep-alive", "null").isEmpty())
    }
}
