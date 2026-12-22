package br.cacheta.regras

import kotlin.random.Random

/** As sete peças do Tetris. [nomeFalado] é como a voz as chama. */
enum class TipoDePeca(val nomeFalado: String, val tamanho: Int, val base: List<Pair<Int, Int>>) {
    I("barra", 4, listOf(1 to 0, 1 to 1, 1 to 2, 1 to 3)),
    O("quadrado", 2, listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1)),
    T("pirâmide", 3, listOf(0 to 1, 1 to 0, 1 to 1, 1 to 2)),
    S("zigue-zague direito", 3, listOf(0 to 1, 0 to 2, 1 to 0, 1 to 1)),
    Z("zigue-zague esquerdo", 3, listOf(0 to 0, 0 to 1, 1 to 1, 1 to 2)),
    J("gancho esquerdo", 3, listOf(0 to 0, 1 to 0, 1 to 1, 1 to 2)),
    L("gancho direito", 3, listOf(0 to 2, 1 to 0, 1 to 1, 1 to 2)),
    /** Só existe no modo com bomba: uma célula só, que destrói tudo ao pousar. */
    BOMBA("bomba", 1, listOf(0 to 0));

    /** Células (linha, coluna) da peça girada [giros] vezes no sentido horário, dentro da caixa dela. */
    fun celulas(giros: Int): List<Pair<Int, Int>> {
        var atual = base
        repeat(((giros % 4) + 4) % 4) { atual = atual.map { (l, c) -> c to (tamanho - 1 - l) } }
        return atual
    }

    companion object {
        /** As sete peças de verdade, sem a bomba. */
        val comuns: List<TipoDePeca> get() = values().filter { it != BOMBA }
    }
}

/** Jeitos de jogar, como os vários jogos dentro dos aparelhinhos "9999 em 1". */
enum class ModoDeJogo(val nome: String, val explicacao: String) {
    CLASSICO("Clássico", "as sete peças de sempre"),
    BOMBA("Com bomba", "de vez em quando vem uma bomba; quando ela pousa, destrói todos os blocos e a tela fica limpa"),
    QUADRADOS("Só quadrados", "só vêm peças quadradas, é só ir encaixando"),
    SEM_DICA("Clássico sem dicas", "as sete peças de sempre, e o botão de dica não funciona")
}

/** O que aconteceu depois de uma jogada. */
class Lance(
    val moveu: Boolean,
    val travou: Boolean = false,
    val linhasFeitas: Int = 0,
    val nivelSubiu: Boolean = false,
    val fim: Boolean = false,
    val explodiu: Boolean = false,
    val blocosDestruidos: Int = 0
)

/**
 * Tetris clássico: tabuleiro de 10 colunas por 20 linhas, sorteio em "sacos" de sete peças.
 * Nada aqui depende do Android, então dá para testar à vontade.
 */
class Tetris(private val random: Random = Random.Default, val modo: ModoDeJogo = ModoDeJogo.CLASSICO) {

    private val grade = Array(LINHAS) { IntArray(COLUNAS) } // 0 = vazio, senão tipo.ordinal + 1

    var tipoAtual: TipoDePeca = TipoDePeca.T
        private set
    var giros = 0
        private set
    var linha = 0
        private set
    var coluna = 0
        private set
    var proxima: TipoDePeca = TipoDePeca.T
        private set

    var pontos = 0
        private set
    var linhas = 0
        private set
    var fimDeJogo = false
        private set

    val nivel: Int
        get() = 1 + linhas / 10

    private val saco = ArrayList<TipoDePeca>()
    private var desdeBomba = 0

    init {
        proxima = sortear()
        nascer()
    }

    /** O que há na célula: 0 vazio, ou o número da peça que a ocupou. */
    fun celula(l: Int, c: Int): Int = grade[l][c]

    /** Células ocupadas pela peça que está caindo. */
    fun celulasDaPeca(): List<Pair<Int, Int>> = posicoes(tipoAtual, giros, linha, coluna)

    /** Onde a peça pararia se fosse solta agora (as mesmas células, mais embaixo). */
    fun celulasDoPouso(): List<Pair<Int, Int>> = posicoes(tipoAtual, giros, linhaDePouso(), coluna)

    fun linhaDePouso(): Int {
        var l = linha
        while (!colide(tipoAtual, giros, l + 1, coluna)) l++
        return l
    }

    /** Altura da pilha onde a peça pousaria: 1 se pousa no chão, 20 se pousa no topo. */
    fun alturaDoPouso(): Int = LINHAS - celulasDoPouso().maxOf { it.first }

    /** Coluna do meio da peça, de 0 a 9. */
    fun colunaDoCentro(): Int {
        val cs = celulasDaPeca().map { it.second }
        return (cs.min() + cs.max()) / 2
    }

    // ---------- jogadas ----------

    /** Se um passo para o lado ainda cabe (-1 esquerda, 1 direita). */
    fun podeMover(d: Int): Boolean = !fimDeJogo && !colide(tipoAtual, giros, linha, coluna + d)

    fun esquerda(): Lance = deslocar(-1)

    fun direita(): Lance = deslocar(1)

    private fun deslocar(d: Int): Lance {
        if (fimDeJogo || colide(tipoAtual, giros, linha, coluna + d)) return Lance(false)
        coluna += d
        return Lance(true)
    }

    /** Para onde a peça iria ao girar a partir de (giros, linha, coluna), empurrando para os lados ou para baixo. Null se não dá. */
    private fun giroPossivel(g: Int, l: Int, c: Int): Triple<Int, Int, Int>? {
        val novo = (g + 1) % 4
        for (abaixo in intArrayOf(0, 1)) {
            for (empurrao in intArrayOf(0, -1, 1, -2, 2)) {
                if (!colide(tipoAtual, novo, l + abaixo, c + empurrao)) return Triple(novo, l + abaixo, c + empurrao)
            }
        }
        return null
    }

    /** Gira no sentido horário, empurrando um pouco para os lados (ou para baixo) se a peça estiver encostada. */
    fun girar(): Lance {
        if (fimDeJogo || tipoAtual == TipoDePeca.O || tipoAtual == TipoDePeca.BOMBA) return Lance(false)
        val r = giroPossivel(giros, linha, coluna) ?: return Lance(false)
        giros = r.first
        linha = r.second
        coluna = r.third
        return Lance(true)
    }

    /** Desce uma linha. Se não der, a peça trava no lugar. */
    fun descer(): Lance {
        if (fimDeJogo) return Lance(false)
        if (!colide(tipoAtual, giros, linha + 1, coluna)) {
            linha++
            return Lance(true)
        }
        return travar()
    }

    /** Desce uma linha por conta do jogador (vale um ponto). */
    fun descerComPonto(): Lance {
        val r = descer()
        if (r.moveu) pontos += 1
        return r
    }

    /** Solta a peça até o fim e trava. */
    fun soltar(): Lance {
        if (fimDeJogo) return Lance(false)
        val destino = linhaDePouso()
        pontos += 2 * (destino - linha)
        linha = destino
        return travar()
    }

    private fun travar(): Lance {
        if (tipoAtual == TipoDePeca.BOMBA) {
            val blocos = grade.sumOf { linhaDaGrade -> linhaDaGrade.count { it != 0 } }
            for (l in 0 until LINHAS) grade[l] = IntArray(COLUNAS)
            pontos += blocos * 10 * nivel
            nascer()
            return Lance(moveu = true, travou = true, fim = fimDeJogo, explodiu = true, blocosDestruidos = blocos)
        }
        for ((l, c) in celulasDaPeca()) grade[l][c] = tipoAtual.ordinal + 1
        val feitas = limparLinhas()
        val nivelAntes = nivel
        linhas += feitas
        pontos += nivelAntes * when (feitas) {
            0 -> 0
            1 -> 100
            2 -> 300
            3 -> 500
            else -> 800
        }
        val subiu = nivel > nivelAntes
        nascer()
        return Lance(moveu = true, travou = true, linhasFeitas = feitas, nivelSubiu = subiu, fim = fimDeJogo)
    }

    private fun limparLinhas(): Int {
        var feitas = 0
        var l = LINHAS - 1
        while (l >= 0) {
            if (grade[l].all { it != 0 }) {
                for (k in l downTo 1) grade[k] = grade[k - 1]
                grade[0] = IntArray(COLUNAS)
                feitas++
            } else {
                l--
            }
        }
        return feitas
    }

    // ---------- descrição para a voz ----------

    /** Como a peça está virada agora, dito de um jeito que dá para imaginar. */
    fun orientacao(): String = orientacaoDe(giros % 4)

    fun orientacaoDe(g: Int): String {
        val emPe = g % 2 == 1
        return when (tipoAtual) {
            TipoDePeca.O -> "quadrado"
            TipoDePeca.BOMBA -> "bomba"
            TipoDePeca.I -> if (emPe) "em pé, quatro na vertical" else "deitada, quatro na horizontal"
            TipoDePeca.S, TipoDePeca.Z -> if (emPe) "em pé" else "deitada"
            TipoDePeca.T -> when (g) {
                0 -> "com a ponta para cima"
                1 -> "com a ponta para a direita"
                2 -> "com a ponta para baixo"
                else -> "com a ponta para a esquerda"
            }
            TipoDePeca.J -> when (g) {
                0 -> "três na horizontal, com um bloco em cima à esquerda"
                1 -> "três na vertical, com um bloco em cima à direita"
                2 -> "três na horizontal, com um bloco embaixo à direita"
                else -> "três na vertical, com um bloco embaixo à esquerda"
            }
            TipoDePeca.L -> when (g) {
                0 -> "três na horizontal, com um bloco em cima à direita"
                1 -> "três na vertical, com um bloco embaixo à direita"
                2 -> "três na horizontal, com um bloco embaixo à esquerda"
                else -> "três na vertical, com um bloco em cima à esquerda"
            }
        }
    }

    /** Altura de cada coluna (0 = vazia), da esquerda para a direita. */
    fun alturas(): IntArray =
        IntArray(COLUNAS) { c ->
            val topo = (0 until LINHAS).firstOrNull { grade[it][c] != 0 }
            if (topo == null) 0 else LINHAS - topo
        }

    /** Quantos buracos (células vazias com algo por cima) há em cada coluna. */
    fun buracos(): IntArray =
        IntArray(COLUNAS) { c ->
            val topo = (0 until LINHAS).firstOrNull { grade[it][c] != 0 }
            if (topo == null) 0 else (topo until LINHAS).count { grade[it][c] == 0 }
        }

    fun descreverTabuleiro(): String {
        val a = alturas()
        val b = buracos()
        val texto = StringBuilder("Alturas das colunas, da esquerda para a direita: ${a.joinToString(", ")}.")
        val comBuraco = (0 until COLUNAS).filter { b[it] > 0 }
        if (comBuraco.isNotEmpty()) {
            texto.append(" Buracos: ").append(comBuraco.joinToString("; ") { "${b[it]} na coluna ${it + 1}" }).append(".")
        }
        val cs = celulasDaPeca().map { it.second }
        texto.append(" A peça ${tipoAtual.nomeFalado} está nas colunas ${cs.min() + 1} a ${cs.max() + 1}.")
        return texto.toString()
    }

    // ---------- dica ----------

    /** O melhor lugar que o jogo acha para a peça: quantos giros a mais, e as colunas (de 0 a 9) que ela ocuparia. */
    class Dica(val girosAMais: Int, val giros: Int, val primeiraColuna: Int, val ultimaColuna: Int, val linhasFeitas: Int)

    fun dica(): Dica? {
        if (fimDeJogo) return null
        if (tipoAtual == TipoDePeca.BOMBA || modo == ModoDeJogo.SEM_DICA) return null
        var melhor: Dica? = null
        var melhorNota = Double.NEGATIVE_INFINITY
        // Só vale o que dá para fazer de verdade a partir de onde a peça está agora:
        // girar k vezes aqui mesmo, andar de lado na linha em que ela estiver e soltar.
        var g = giros
        var l = linha
        var c = coluna
        val maxGiros = if (tipoAtual == TipoDePeca.O) 1 else 4
        for (k in 0 until maxGiros) {
            if (k > 0) {
                val r = giroPossivel(g, l, c) ?: break
                g = r.first; l = r.second; c = r.third
            }
            var esq = c
            while (!colide(tipoAtual, g, l, esq - 1)) esq--
            var dir = c
            while (!colide(tipoAtual, g, l, dir + 1)) dir++
            for (col in esq..dir) {
                var pouso = l
                while (!colide(tipoAtual, g, pouso + 1, col)) pouso++
                val cel = posicoes(tipoAtual, g, pouso, col)
                val copia = Array(LINHAS) { grade[it].clone() }
                for ((pl, pc) in cel) copia[pl][pc] = 1
                val completas = (0 until LINHAS).filter { r -> copia[r].all { it != 0 } }
                val sobra = (0 until LINHAS).filter { it !in completas }.map { copia[it] }
                val limpa = Array(LINHAS) { i -> if (i < completas.size) IntArray(COLUNAS) else sobra[i - completas.size] }
                val nota = avaliar(limpa, completas.size)
                if (nota > melhorNota) {
                    melhorNota = nota
                    val cols = cel.map { it.second }
                    melhor = Dica(k, g, cols.min(), cols.max(), completas.size)
                }
            }
        }
        return melhor
    }

    private fun avaliar(g: Array<IntArray>, linhasFeitas: Int): Double {
        var altura = 0
        var buracosTotal = 0
        val alts = IntArray(COLUNAS)
        for (c in 0 until COLUNAS) {
            val topo = (0 until LINHAS).firstOrNull { g[it][c] != 0 }
            if (topo != null) {
                alts[c] = LINHAS - topo
                altura += alts[c]
                buracosTotal += (topo until LINHAS).count { g[it][c] == 0 }
            }
        }
        var irregular = 0
        for (c in 0 until COLUNAS - 1) irregular += kotlin.math.abs(alts[c] - alts[c + 1])
        return -0.51 * altura + 0.76 * linhasFeitas * 3 - 0.36 * buracosTotal * 2 - 0.18 * irregular
    }

    // ---------- apoio ----------

    private fun posicoes(tipo: TipoDePeca, g: Int, l: Int, c: Int): List<Pair<Int, Int>> =
        tipo.celulas(g).map { (dl, dc) -> (l + dl) to (c + dc) }

    private fun colide(tipo: TipoDePeca, g: Int, l: Int, c: Int): Boolean =
        posicoes(tipo, g, l, c).any { (pl, pc) ->
            pl < 0 || pl >= LINHAS || pc < 0 || pc >= COLUNAS || grade[pl][pc] != 0
        }

    private fun nascer() {
        tipoAtual = proxima
        proxima = sortear()
        giros = 0
        val cel = tipoAtual.celulas(0)
        linha = -cel.minOf { it.first }
        coluna = (COLUNAS - tipoAtual.tamanho) / 2
        if (colide(tipoAtual, giros, linha, coluna)) fimDeJogo = true
    }

    private fun sortear(): TipoDePeca {
        if (modo == ModoDeJogo.QUADRADOS) return TipoDePeca.O
        if (modo == ModoDeJogo.BOMBA) {
            desdeBomba++
            if (desdeBomba >= 14 || (desdeBomba >= 8 && random.nextInt(4) == 0)) {
                desdeBomba = 0
                return TipoDePeca.BOMBA
            }
        }
        if (saco.isEmpty()) {
            saco.addAll(TipoDePeca.comuns)
            saco.shuffle(random)
        }
        return saco.removeAt(saco.size - 1)
    }

    /** Só para testes: enche a linha de baixo para cima, deixando livres as colunas pedidas. */
    internal fun preencherLinha(l: Int, livres: Set<Int>) {
        for (c in 0 until COLUNAS) grade[l][c] = if (c in livres) 0 else 1
    }

    companion object {
        const val LINHAS = 20
        const val COLUNAS = 10
    }
}
