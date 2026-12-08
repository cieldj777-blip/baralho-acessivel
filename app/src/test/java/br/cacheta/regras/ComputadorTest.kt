package br.cacheta.regras

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ComputadorTest {

    private val coringa = Carta(7, Naipe.PAUS)

    private fun c(valor: Int, naipe: Naipe) = Carta(valor, naipe)

    @Test
    fun planoEncontraTresJogosEmNoveCartas() {
        val mao = listOf(
            c(1, Naipe.ESPADAS), c(1, Naipe.COPAS), c(1, Naipe.OUROS),
            c(2, Naipe.PAUS), c(3, Naipe.PAUS), c(4, Naipe.PAUS),
            c(7, Naipe.OUROS), c(8, Naipe.OUROS), c(9, Naipe.OUROS)
        )
        val plano = Computador.melhorPlano(mao, coringa)
        assertEquals(3, plano.size)
        assertEquals(9, plano.sumOf { it.size })
    }

    @Test
    fun planoUsaOCoringaParaCompletarUmJogo() {
        val mao = listOf(c(8, Naipe.OUROS), c(9, Naipe.OUROS), coringa, c(2, Naipe.COPAS))
        val plano = Computador.melhorPlano(mao, coringa)
        assertEquals(1, plano.size)
        assertEquals(3, plano[0].size)
    }

    @Test
    fun planoVazioQuandoNaoHaJogo() {
        val mao = listOf(c(2, Naipe.OUROS), c(5, Naipe.COPAS), c(9, Naipe.PAUS), c(12, Naipe.ESPADAS))
        assertTrue(Computador.melhorPlano(mao, coringa).isEmpty())
    }

    @Test
    fun pifeSemCoringaNaoUsaCartaComoCoringa() {
        val mao = listOf(c(8, Naipe.OUROS), c(9, Naipe.OUROS), coringa, c(2, Naipe.COPAS))
        assertTrue(Computador.melhorPlano(mao, null).isEmpty())
    }

    @Test
    fun partidasInteirasDoComputadorMantemAsCartasEPassamAVez() {
        for (comCoringa in listOf(true, false)) rodarPartidas(comCoringa)
    }

    private fun rodarPartidas(comCoringa: Boolean) {
        repeat(200) { semente ->
            val partida = Partida(listOf("A", "B"), semente % 2, Random(semente), 0, comCoringa)
            var jogadas = 0
            while (partida.vencedor == null && jogadas < 400) {
                val antes = partida.jogadorDaVez
                val falas = Computador.jogarVez(partida)
                assertTrue(falas.isNotEmpty())
                val total = partida.jogadores.sumOf { j -> j.mao.size + j.jogosNaMesa.sumOf { it.size } } +
                    partida.cartasNoBolo + partida.cartasNoDescarte
                assertEquals(52, total)
                if (partida.vencedor == null) assertTrue(partida.jogadorDaVez != antes)
                jogadas++
            }
            if (partida.vencedor != null) assertNotNull(partida.vencedor)
        }
    }
}
