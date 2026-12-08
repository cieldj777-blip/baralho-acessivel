package br.cacheta.rede

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProtocoloTest {

    @Test
    fun limparTiraOsSeparadores() {
        assertEquals("Ana Maria", Protocolo.limpar("Ana|Maria"))
        assertEquals("a b", Protocolo.limpar("a;b"))
        assertEquals("linha1 linha2", Protocolo.limpar("linha1\nlinha2"))
    }

    @Test
    fun limparCortaNomesLongos() {
        assertEquals(30, Protocolo.limpar("x".repeat(100)).length)
    }

    @Test
    fun salaIdaEVolta() {
        val nomes = listOf("Maciel", "Geofilho", "Ana")
        val linha = Protocolo.sala(nomes)
        val partes = Protocolo.partes(linha)
        assertEquals("SALA", partes[0])
        assertEquals(nomes, Protocolo.nomesDaSala(partes[1]))
    }

    @Test
    fun mensagemGuardaOTextoInteiro() {
        val linha = Protocolo.mensagem("Ana", "olá, tudo bem?")
        val partes = Protocolo.partes(linha)
        assertEquals(listOf("MSG", "Ana", "olá, tudo bem?"), partes)
        assertFalse(linha.contains("\n"))
    }

    @Test
    fun nomesRepetidosGanhamNumero() {
        assertEquals("Ana", Protocolo.nomeUnico("Ana", listOf("Maciel")))
        assertEquals("Ana 2", Protocolo.nomeUnico("Ana", listOf("Maciel", "Ana")))
        assertEquals("Ana 3", Protocolo.nomeUnico("Ana", listOf("Ana", "Ana 2")))
        assertEquals("Amigo", Protocolo.nomeUnico("  ", listOf("Maciel")))
    }
}
