package br.cacheta.regras

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MesaDeJogoTest {

    private fun nomes(quantidade: Int) = listOf("Ana", "Beto", "Carla", "Davi").take(quantidade)

    @Test
    fun codigoDeCartaIdaEVolta() {
        for (carta in Baralho.novo()) {
            assertEquals(carta, Carta.deCodigo(carta.codigo))
        }
    }

    @Test
    fun visaoIdaEVolta() {
        for (jogadores in 2..4) {
            for (cacheta in listOf(true, false)) {
                for (semente in 1..20) {
                    val partida = Partida(nomes(jogadores), 0, Random(semente), -1, cacheta)
                    for (i in 0 until jogadores) {
                        val visao = partida.visaoPara(i)
                        assertEquals(visao, VisaoDoJogo.decodificar(visao.codificar()))
                    }
                }
            }
        }
    }

    @Test
    fun visaoComJogosBaixadosIdaEVolta() {
        val partida = Partida(nomes(3), 0, Random(5), -1, false)
        val mesa = MesaDeJogo(partida)
        repeat(30) {
            if (!partida.terminada) jogarUmaVez(mesa)
        }
        for (i in 0 until 3) {
            val visao = partida.visaoPara(i)
            assertEquals(visao, VisaoDoJogo.decodificar(visao.codificar()))
        }
    }

    @Test
    fun textoQuebradoNaoViraVisao() {
        assertNull(VisaoDoJogo.decodificar("isso não é uma visão"))
        assertNull(VisaoDoJogo.decodificar(""))
    }

    @Test
    fun acaoIdaEVolta() {
        val baixar = Acao.Baixar(listOf(Carta(7, Naipe.PAUS), Carta(8, Naipe.PAUS), Carta(9, Naipe.PAUS)))
        val decodificada = Acao.decodificar(baixar.tipo(), baixar.argumentos()) as Acao.Baixar
        assertEquals(baixar.cartas, decodificada.cartas)
        val descartar = Acao.decodificar("DESCARTAR", "13O") as Acao.Descartar
        assertEquals(Carta(13, Naipe.OUROS), descartar.carta)
        assertNotNull(Acao.decodificar("COMPRAR", ""))
        assertNull(Acao.decodificar("VOAR", ""))
        assertNull(Acao.decodificar("DESCARTAR", "lixo"))
    }

    @Test
    fun foraDaVezSoQuemPediuRecebeOAviso() {
        val partida = Partida(nomes(3), 0, Random(1), -1, true)
        val mesa = MesaDeJogo(partida)
        val resposta = mesa.executar(2, Acao.Comprar)
        assertEquals(1, resposta.size)
        val entrega = resposta.getValue(2)
        assertFalse(entrega.ok)
        assertTrue(entrega.fala.contains("Vez de Ana"))
        assertEquals(0, partida.jogadorDaVez)
        assertEquals(9, partida.jogadores[2].mao.size)
    }

    @Test
    fun quemCompraDoBoloSoRevelaAsuaCarta() {
        val partida = Partida(nomes(3), 0, Random(2), -1, true)
        val mesa = MesaDeJogo(partida)
        val resposta = mesa.executar(0, Acao.Comprar)
        assertTrue(resposta.getValue(0).fala.startsWith("Você comprou do bolo: "))
        assertEquals("Ana comprou do bolo.", resposta.getValue(1).fala)
        assertEquals("Ana comprou do bolo.", resposta.getValue(2).fala)
        assertTrue(resposta.getValue(0).foco.startsWith("carta:"))
        assertEquals("nenhum", resposta.getValue(1).foco)
        // cada um vê a própria mão, e só ela
        assertEquals(10, resposta.getValue(0).visao.minhaMao.size)
        assertEquals(9, resposta.getValue(1).visao.minhaMao.size)
        assertEquals(10, resposta.getValue(1).visao.quantidadeNaMao[0])
    }

    @Test
    fun aVezPassaEExisteAvisoParaTodos() {
        val partida = Partida(nomes(3), 0, Random(3), -1, true)
        val mesa = MesaDeJogo(partida)
        mesa.executar(0, Acao.Comprar)
        val carta = partida.jogadores[0].mao[0]
        val resposta = mesa.executar(0, Acao.Descartar(carta))
        assertTrue(resposta.getValue(0).fala.contains("Você descartou"))
        assertTrue(resposta.getValue(0).fala.endsWith("Vez de Beto."))
        assertTrue(resposta.getValue(1).fala.endsWith("Sua vez. Compre do bolo ou pegue o descarte."))
        assertTrue(resposta.getValue(2).fala.endsWith("Vez de Beto."))
        assertEquals(1, partida.jogadorDaVez)
    }

    @Test
    fun empateAvisaTodos() {
        val partida = Partida(nomes(4), 0, Random(4), -1, true)
        val mesa = MesaDeJogo(partida)
        val resposta = mesa.encerrarComEmpate("Alguém saiu. A partida terminou.")
        assertEquals(4, resposta.size)
        for (entrega in resposta.values) {
            assertTrue(entrega.visao.empate)
            assertTrue(entrega.visao.fimDeJogo)
        }
        assertFalse(mesa.executar(0, Acao.Comprar).getValue(0).ok)
    }

    @Test
    fun partidasCompletasComDoisATresEQuatroJogadores() {
        for (jogadores in 2..4) {
            for (cacheta in listOf(true, false)) {
                for (semente in 1..40) {
                    val partida = Partida(nomes(jogadores), semente % jogadores, Random(semente), -1, cacheta)
                    val mesa = MesaDeJogo(partida)
                    var jogadas = 0
                    while (!partida.terminada && jogadas < 800) {
                        jogarUmaVez(mesa)
                        jogadas++
                        val total = partida.jogadores.sumOf { it.mao.size + it.jogosNaMesa.sumOf { jogo -> jogo.size } } +
                            partida.cartasNoBolo + partida.cartasNoDescarte
                        assertEquals(52, total)
                    }
                }
            }
        }
    }

    /** Joga uma vez inteira de quem está com a vez, só pela mesa, como o jogo em rede faz. */
    private fun jogarUmaVez(mesa: MesaDeJogo) {
        val partida = mesa.partida
        val indice = partida.jogadorDaVez
        val jogador = partida.jogadores[indice]

        confere(mesa.executar(indice, Acao.Comprar), partida, indice)
        if (partida.terminada) return

        for (jogo in Computador.melhorPlano(jogador.mao.toList(), partida.coringa)) {
            confere(mesa.executar(indice, Acao.Baixar(jogo)), partida, indice)
            if (partida.terminada) return
        }
        val descartavel = jogador.mao.firstOrNull { it != partida.coringa } ?: jogador.mao.first()
        confere(mesa.executar(indice, Acao.Descartar(descartavel)), partida, indice)
    }

    private fun confere(entregas: Map<Int, Entrega>, partida: Partida, autor: Int) {
        assertTrue(entregas.getValue(autor).ok)
        assertEquals(partida.jogadores.size, entregas.size)
        for ((i, entrega) in entregas) {
            val visao = entrega.visao
            assertEquals(i, visao.meuIndice)
            assertEquals(partida.jogadores[i].mao.size, visao.minhaMao.size)
            assertEquals(visao, VisaoDoJogo.decodificar(visao.codificar()))
            // quem não jogou nunca ouve o nome de uma carta que foi comprada do bolo por outro
            if (i != autor && entrega.fala.contains("comprou do bolo")) {
                assertFalse(entrega.fala.contains(":"))
            }
        }
    }
}
