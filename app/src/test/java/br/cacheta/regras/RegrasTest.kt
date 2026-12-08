package br.cacheta.regras

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasTest {

    private val coringa = Carta(7, Naipe.PAUS)

    private fun c(valor: Int, naipe: Naipe) = Carta(valor, naipe)

    @Test
    fun trincaDeAses() {
        val jogo = listOf(c(1, Naipe.ESPADAS), c(1, Naipe.COPAS), c(1, Naipe.OUROS))
        assertEquals(TipoJogo.TRINCA, Regras.classificar(jogo, coringa))
    }

    @Test
    fun sequenciaSimples() {
        val jogo = listOf(c(2, Naipe.PAUS), c(3, Naipe.PAUS), c(4, Naipe.PAUS))
        assertEquals(TipoJogo.SEQUENCIA, Regras.classificar(jogo, coringa))
    }

    @Test
    fun exemploDoCoringaDoUsuario() {
        val jogo = listOf(c(8, Naipe.OUROS), c(9, Naipe.OUROS), coringa)
        assertTrue(Regras.ehJogoValido(jogo, coringa))
    }

    @Test
    fun asDepoisDoRei() {
        val jogo = listOf(c(12, Naipe.OUROS), c(13, Naipe.OUROS), c(1, Naipe.OUROS))
        assertTrue(Regras.ehJogoValido(jogo, coringa))
    }

    @Test
    fun asAntesDoDois() {
        val jogo = listOf(c(1, Naipe.OUROS), c(2, Naipe.OUROS), c(3, Naipe.OUROS))
        assertTrue(Regras.ehJogoValido(jogo, coringa))
    }

    @Test
    fun sequenciaNaoDaAVolta() {
        val jogo = listOf(c(13, Naipe.OUROS), c(1, Naipe.OUROS), c(2, Naipe.OUROS))
        assertFalse(Regras.ehJogoValido(jogo, coringa))
    }

    @Test
    fun sequenciaComNaipesDiferentesNaoVale() {
        val jogo = listOf(c(2, Naipe.PAUS), c(3, Naipe.OUROS), c(4, Naipe.ESPADAS))
        assertNull(Regras.classificar(jogo, coringa))
    }

    @Test
    fun coringaCompletaTrinca() {
        val jogo = listOf(c(10, Naipe.PAUS), c(10, Naipe.OUROS), coringa)
        assertEquals(TipoJogo.TRINCA, Regras.classificar(jogo, coringa))
    }

    @Test
    fun duplicataNaoVale() {
        val jogo = listOf(c(10, Naipe.PAUS), c(10, Naipe.PAUS), coringa)
        assertFalse(Regras.ehJogoValido(jogo, coringa))
    }

    @Test
    fun coringaNaoCobreDuasLacunas() {
        val jogo = listOf(c(2, Naipe.OUROS), c(5, Naipe.OUROS), coringa)
        assertFalse(Regras.ehJogoValido(jogo, coringa))
    }

    @Test
    fun coringaCobreUmaLacuna() {
        val jogo = listOf(c(2, Naipe.OUROS), c(4, Naipe.OUROS), coringa)
        assertTrue(Regras.ehJogoValido(jogo, coringa))
    }

    @Test
    fun duasCartasNaoFormamJogo() {
        val jogo = listOf(c(2, Naipe.OUROS), c(3, Naipe.OUROS))
        assertFalse(Regras.ehJogoValido(jogo, coringa))
    }

    @Test
    fun partidaComecaComNoveCartasECoringa() {
        val partida = Partida(listOf("A", "B"))
        assertEquals(9, partida.jogadores[0].mao.size)
        assertEquals(9, partida.jogadores[1].mao.size)
        // O coringa virado volta para o bolo, então ele continua no jogo.
        assertEquals(52 - 18, partida.cartasNoBolo)
    }

    @Test
    fun coringaContinuaNoJogo() {
        repeat(50) { semente ->
            val partida = Partida(listOf("A", "B"), 0, kotlin.random.Random(semente))
            val todas = partida.jogadores.flatMap { it.mao }.toMutableList()
            val noBolo = partida.cartasNoBolo
            assertEquals(18, todas.size)
            assertEquals(34, noBolo)
        }
    }

    @Test
    fun pifeNaoTemCoringa() {
        val partida = Partida(listOf("A", "B"), 0, kotlin.random.Random(3), 0, false)
        assertNull(partida.coringa)
        assertEquals(34, partida.cartasNoBolo)
    }

    @Test
    fun pifeSoAceitaTrincaESequenciaDeVerdade() {
        // No pife, 8 e 9 de ouros com um 7 de paus não formam jogo.
        val falso = listOf(c(8, Naipe.OUROS), c(9, Naipe.OUROS), c(7, Naipe.PAUS))
        assertNull(Regras.classificar(falso, null))
        // Duas cartas iguais e uma diferente também não.
        val duasIguais = listOf(c(10, Naipe.PAUS), c(10, Naipe.OUROS), c(4, Naipe.COPAS))
        assertNull(Regras.classificar(duasIguais, null))
        // Mas trinca e sequência de verdade valem.
        assertEquals(TipoJogo.TRINCA, Regras.classificar(listOf(c(10, Naipe.PAUS), c(10, Naipe.OUROS), c(10, Naipe.COPAS)), null))
        assertEquals(TipoJogo.SEQUENCIA, Regras.classificar(listOf(c(7, Naipe.PAUS), c(8, Naipe.PAUS), c(9, Naipe.PAUS)), null))
    }

    @Test
    fun computadorNaoRevelaACartaQueComprou() {
        val partida = Partida(listOf("Você", "Computador"), 1, kotlin.random.Random(7), 0)
        val resultado = partida.comprarDoBolo()
        assertTrue(resultado.ok)
        assertFalse(resultado.mensagem.contains(" de "))
    }
}
