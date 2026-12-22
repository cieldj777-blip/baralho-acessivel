package br.cacheta.regras

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TetrisTest {

    @Test
    fun todasAsPecasTemQuatroCelulasEGiramSemSair() {
        for (tipo in TipoDePeca.comuns) {
            for (g in 0..3) {
                val cel = tipo.celulas(g)
                assertEquals(4, cel.size)
                assertEquals(4, cel.toSet().size)
                assertTrue(cel.all { (l, c) -> l in 0 until tipo.tamanho && c in 0 until tipo.tamanho })
            }
            assertEquals(tipo.celulas(0).toSet(), tipo.celulas(4).toSet())
        }
    }

    @Test
    fun sacoDeSetePecasNaoRepete() {
        val jogo = Tetris(Random(1))
        val vistas = ArrayList<TipoDePeca>()
        vistas.add(jogo.tipoAtual)
        repeat(6) {
            jogo.soltar()
            vistas.add(jogo.tipoAtual)
        }
        // as sete primeiras peças saem de um único saco
        assertEquals(7, vistas.toSet().size)
    }

    @Test
    fun peçaNasceNoTopoEAndaAteAsParedes() {
        val jogo = Tetris(Random(2))
        assertTrue(jogo.celulasDaPeca().all { it.first >= 0 })
        assertEquals(0, jogo.celulasDaPeca().minOf { it.first })
        while (jogo.esquerda().moveu) { }
        assertEquals(0, jogo.celulasDaPeca().minOf { it.second })
        assertFalse(jogo.esquerda().moveu)
        while (jogo.direita().moveu) { }
        assertEquals(Tetris.COLUNAS - 1, jogo.celulasDaPeca().maxOf { it.second })
    }

    @Test
    fun soltarTravaNoChao() {
        val jogo = Tetris(Random(3))
        val pouso = jogo.celulasDoPouso()
        val r = jogo.soltar()
        assertTrue(r.travou)
        for ((l, c) in pouso) assertTrue(jogo.celula(l, c) != 0)
        assertEquals(Tetris.LINHAS - 1, pouso.maxOf { it.first })
    }

    @Test
    fun girarNaParedeEmpurraAPeca() {
        val jogo = Tetris(Random(4))
        while (jogo.esquerda().moveu) { }
        repeat(8) {
            jogo.girar()
            assertTrue(jogo.celulasDaPeca().all { it.second in 0 until Tetris.COLUNAS })
        }
    }

    @Test
    fun linhaCompletaSomeEPontua() {
        val jogo = Tetris(Random(5))
        // enche a última linha, deixando livres as colunas por onde a peça vai cair
        val colunas = jogo.celulasDoPouso().filter { it.first == Tetris.LINHAS - 1 }.map { it.second }.toSet()
        jogo.preencherLinha(Tetris.LINHAS - 1, colunas)
        val pontosAntes = jogo.pontos
        val r = jogo.soltar()
        assertEquals(1, r.linhasFeitas)
        assertEquals(1, jogo.linhas)
        assertTrue(jogo.pontos > pontosAntes + 99)
    }

    @Test
    fun fimDeJogoQuandoAPilhaChegaNoTopo() {
        val jogo = Tetris(Random(6))
        var voltas = 0
        while (!jogo.fimDeJogo && voltas++ < 200) jogo.soltar()
        assertTrue(jogo.fimDeJogo)
        assertFalse(jogo.esquerda().moveu)
        assertFalse(jogo.soltar().moveu)
    }

    @Test
    fun descricoesDoTabuleiro() {
        val jogo = Tetris(Random(7))
        assertEquals(10, jogo.alturas().size)
        assertTrue(jogo.descreverTabuleiro().contains("Alturas das colunas"))
        jogo.soltar()
        assertTrue(jogo.alturas().any { it > 0 })
        assertTrue(jogo.alturaDoPouso() in 1..Tetris.LINHAS)
        assertTrue(jogo.colunaDoCentro() in 0 until Tetris.COLUNAS)
    }

    @Test
    fun partidasAleatoriasNaoQuebramNada() {
        for (semente in 1..50) {
            val jogo = Tetris(Random(semente))
            val sorteio = Random(semente + 100)
            var passos = 0
            while (!jogo.fimDeJogo && passos++ < 3000) {
                when (sorteio.nextInt(6)) {
                    0 -> jogo.esquerda()
                    1 -> jogo.direita()
                    2 -> jogo.girar()
                    3 -> jogo.descer()
                    4 -> jogo.descerComPonto()
                    else -> if (sorteio.nextInt(4) == 0) jogo.soltar()
                }
                if (!jogo.fimDeJogo) {
                    val peca = jogo.celulasDaPeca()
                    assertTrue(peca.all { (l, c) -> l in 0 until Tetris.LINHAS && c in 0 until Tetris.COLUNAS && jogo.celula(l, c) == 0 })
                }
            }
        }
    }

    @Test
    fun orientacaoMudaAoGirar() {
        for (semente in 1..14) {
            val jogo = Tetris(Random(semente))
            if (jogo.tipoAtual == TipoDePeca.O) continue
            val vistas = HashSet<String>()
            vistas.add(jogo.orientacao())
            repeat(3) {
                assertTrue(jogo.girar().moveu)
                vistas.add(jogo.orientacao())
            }
            // barra, S e Z têm duas posições; as outras (menos o quadrado) têm quatro
            val esperado = if (jogo.tipoAtual in listOf(TipoDePeca.I, TipoDePeca.S, TipoDePeca.Z)) 2 else 4
            assertEquals(esperado, vistas.size)
        }
    }

    @Test
    fun modoQuadradosSoTemQuadrados() {
        val jogo = Tetris(Random(1), ModoDeJogo.QUADRADOS)
        repeat(10) {
            assertEquals(TipoDePeca.O, jogo.tipoAtual)
            assertEquals(TipoDePeca.O, jogo.proxima)
            if (jogo.fimDeJogo) return
            jogo.soltar()
        }
    }

    @Test
    fun bombaApareceELimpaATela() {
        for (semente in 1..5) {
            val jogo = Tetris(Random(semente), ModoDeJogo.BOMBA)
            var bombas = 0
            var passos = 0
            while (!jogo.fimDeJogo && passos < 400) {
                passos++
                if (jogo.tipoAtual == TipoDePeca.BOMBA) {
                    bombas++
                    assertFalse(jogo.girar().moveu)
                    val r = jogo.soltar()
                    assertTrue(r.explodiu)
                    assertEquals(0, jogo.alturas().sum())
                } else {
                    // espalha as peças para a partida durar
                    if (passos % 2 == 0) repeat(passos % 5) { jogo.esquerda() } else repeat(passos % 5) { jogo.direita() }
                    jogo.soltar()
                }
            }
            assertTrue(bombas >= 1)
        }
    }

    @Test
    fun modoClassicoNuncaTemBomba() {
        val jogo = Tetris(Random(9))
        repeat(60) {
            if (jogo.fimDeJogo) return
            assertTrue(jogo.tipoAtual != TipoDePeca.BOMBA)
            jogo.soltar()
        }
    }

    @Test
    fun dicaAcertaOBuracoDoQuadrado() {
        val jogo = Tetris(Random(1), ModoDeJogo.QUADRADOS)
        jogo.preencherLinha(19, setOf(4, 5))
        jogo.preencherLinha(18, setOf(4, 5))
        val dica = jogo.dica()!!
        assertEquals(4, dica.primeiraColuna)
        assertEquals(5, dica.ultimaColuna)
        assertEquals(2, dica.linhasFeitas)
    }

    @Test
    fun dicaSempreVale() {
        for (semente in 1..10) {
            val jogo = Tetris(Random(semente))
            repeat(15) {
                if (jogo.fimDeJogo) return@repeat
                val d = jogo.dica()!!
                repeat(d.girosAMais) { jogo.girar() }
                assertTrue(d.primeiraColuna in 0 until Tetris.COLUNAS && d.ultimaColuna in 0 until Tetris.COLUNAS)
                jogo.soltar()
            }
        }
    }

    @Test
    fun dicaSeguidaComAPecaJaLongeDoTopoFazAsLinhasPrometidas() {
        for (descidas in listOf(0, 4, 8)) {
            for (semente in 1..15) {
                val jogo = Tetris(Random(semente))
                var jogadas = 0
                while (!jogo.fimDeJogo && jogadas < 60) {
                    jogadas++
                    repeat(descidas) { if (!jogo.fimDeJogo) jogo.descer() }
                    if (jogo.fimDeJogo) break
                    val d = jogo.dica()!!
                    repeat(d.girosAMais) { jogo.girar() }
                    var guarda = 30
                    while (guarda-- > 0) {
                        val minima = jogo.celulasDaPeca().minOf { it.second }
                        if (minima == d.primeiraColuna) break
                        val r = if (minima < d.primeiraColuna) jogo.direita() else jogo.esquerda()
                        if (!r.moveu) break
                    }
                    val antes = jogo.linhas
                    jogo.soltar()
                    assertEquals(d.linhasFeitas, jogo.linhas - antes)
                }
            }
        }
    }

    @Test
    fun semDicaNaoDaDica() {
        assertTrue(Tetris(Random(1), ModoDeJogo.SEM_DICA).dica() == null)
        assertTrue(Tetris(Random(1), ModoDeJogo.CLASSICO).dica() != null)
    }
}
