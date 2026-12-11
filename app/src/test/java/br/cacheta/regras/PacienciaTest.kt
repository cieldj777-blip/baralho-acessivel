package br.cacheta.regras

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PacienciaTest {

    private fun total(p: Paciencia): Int =
        p.colunas.sumOf { it.size } + p.bolo.size + p.descarte.size + Naipe.values().sumOf { p.fundacao(it) }

    @Test
    fun distribuicaoInicial() {
        val p = Paciencia(Random(1))
        for (i in 0 until 7) {
            assertEquals(i + 1, p.colunas[i].size)
            assertTrue(p.colunas[i].last().paraCima)
            assertTrue(p.colunas[i].dropLast(1).none { it.paraCima })
        }
        assertEquals(24, p.bolo.size)
        assertEquals(52, total(p))
        assertFalse(p.ganhou)
    }

    @Test
    fun comprarUmaOuTresCartas() {
        val um = Paciencia(Random(2), 1)
        um.comprar()
        assertEquals(1, um.descarte.size)
        val tres = Paciencia(Random(2), 3)
        tres.comprar()
        assertEquals(3, tres.descarte.size)
        assertEquals(21, tres.bolo.size)
    }

    @Test
    fun descarteVoltaParaOBoloQuandoAcaba() {
        val p = Paciencia(Random(3), 1)
        repeat(24) { assertTrue(p.comprar().ok) }
        assertEquals(0, p.bolo.size)
        assertEquals(24, p.descarte.size)
        assertTrue(p.comprar().ok)
        assertEquals(24, p.bolo.size)
        assertEquals(0, p.descarte.size)
        assertEquals(1, p.reciclagens)
    }

    @Test
    fun desfazerVoltaAoEstadoAnterior() {
        for (semente in 1..30) {
            val p = Paciencia(Random(semente), 1)
            val antes = p.descricao()
            p.comprar()
            assertTrue(p.podeDesfazer)
            p.desfazer()
            assertEquals(antes, p.descricao())
        }
    }

    @Test
    fun regrasDeColunaEDeFundacao() {
        val p = Paciencia(Random(4), 1)
        // Uma carta qualquer não vai para a fundação se não for o Ás.
        for (c in 0 until 7) {
            val topo = p.colunas[c].last().carta
            val r = p.mover(Origem.Coluna(c, p.colunas[c].size - 1), Destino.Fundacao)
            assertEquals(topo.valor == 1, r.ok)
            if (r.ok) return
        }
    }

    @Test
    fun partidasAleatoriasMantemAsCartasEAsRegras() {
        for (semente in 1..60) {
            for (compra in listOf(1, 3)) {
                val p = Paciencia(Random(semente), compra)
                val sorteio = Random(semente * 7)
                repeat(400) {
                    when (sorteio.nextInt(4)) {
                        0 -> p.comprar()
                        1 -> p.mover(Origem.Descarte, if (sorteio.nextBoolean()) Destino.Fundacao else Destino.Coluna(sorteio.nextInt(7)))
                        2 -> {
                            val c = sorteio.nextInt(7)
                            if (p.colunas[c].isNotEmpty()) {
                                val i = sorteio.nextInt(p.colunas[c].size)
                                p.mover(Origem.Coluna(c, i), if (sorteio.nextBoolean()) Destino.Fundacao else Destino.Coluna(sorteio.nextInt(7)))
                            }
                        }
                        else -> {
                            // joga uma jogada útil quando houver, com desfazer de vez em quando
                            if (sorteio.nextInt(10) == 0) p.desfazer()
                        }
                    }
                    assertEquals(52, total(p))
                    for (coluna in p.colunas) {
                        // toda coluna não vazia termina com uma carta de frente
                        if (coluna.isNotEmpty()) assertTrue(coluna.last().paraCima)
                        // a parte de frente é uma sequência decrescente alternando as cores
                        val frente = coluna.filter { it.paraCima }.map { it.carta }
                        for (k in 1 until frente.size) {
                            assertEquals(frente[k - 1].valor - 1, frente[k].valor)
                            assertTrue(frente[k - 1].naipe.vermelho != frente[k].naipe.vermelho)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun jogadorGulosoGanhaAlgumas() {
        var vitorias = 0
        for (semente in 1..300) {
            val p = Paciencia(Random(semente), 1)
            var parado = 0
            var passos = 0
            while (!p.ganhou && parado < 200 && p.reciclagens < 8 && passos++ < 5000) {
                if (jogarUmaUtil(p)) parado = 0 else {
                    p.comprar()
                    parado++
                }
            }
            if (p.ganhou) vitorias++
            assertEquals(52, total(p))
        }
        assertTrue(vitorias > 0)
    }

    /** Faz a primeira jogada que ajuda: fundação primeiro, depois colunas que viram carta. */
    private fun jogarUmaUtil(p: Paciencia): Boolean {
        if (p.topoDoDescarte != null && p.mover(Origem.Descarte, Destino.Fundacao).ok) return true
        for (c in 0 until 7) {
            if (p.colunas[c].isNotEmpty() && p.mover(Origem.Coluna(c, p.colunas[c].size - 1), Destino.Fundacao).ok) return true
        }
        for (c in 0 until 7) {
            val coluna = p.colunas[c]
            for (i in coluna.indices) {
                if (!coluna[i].paraCima) continue
                // só mexe quando isso vira uma carta de costas; senão ficaria indo e voltando
                if (i == 0 || coluna[i - 1].paraCima) break
                for (d in 0 until 7) {
                    if (d != c && p.mover(Origem.Coluna(c, i), Destino.Coluna(d)).ok) return true
                }
                break
            }
        }
        if (p.topoDoDescarte != null) {
            for (d in 0 until 7) if (p.mover(Origem.Descarte, Destino.Coluna(d)).ok) return true
        }
        return false
    }
}
