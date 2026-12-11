package br.cacheta.regras

import kotlin.random.Random

/** Uma carta na mesa da paciência: de frente (paraCima) ou de costas. */
data class Posicao(val carta: Carta, val paraCima: Boolean)

/** De onde uma jogada tira a(s) carta(s). */
sealed class Origem {
    object Descarte : Origem()

    /** A carta na posição [indice] da coluna e todas as que estão em cima dela. */
    data class Coluna(val coluna: Int, val indice: Int) : Origem()
    data class Fundacao(val naipe: Naipe) : Origem()
}

/** Para onde a jogada leva a(s) carta(s). */
sealed class Destino {
    data class Coluna(val coluna: Int) : Destino()
    object Fundacao : Destino()
}

val Naipe.vermelho: Boolean
    get() = this == Naipe.OUROS || this == Naipe.COPAS

/**
 * Paciência clássica (Klondike): sete colunas, quatro fundações (do Ás ao Rei, por naipe),
 * um bolo e um descarte. O bolo vira [cartasPorCompra] cartas por vez.
 */
class Paciencia(random: Random = Random.Default, val cartasPorCompra: Int = 1) {

    private class Estado(
        val colunas: List<List<Posicao>>,
        val fundacoes: List<Int>,
        val bolo: List<Carta>,
        val descarte: List<Carta>,
        val reciclagens: Int
    )

    private var colunasInternas: List<MutableList<Posicao>>
    private var fundacoesInternas = IntArray(4) // maior valor já colocado em cada naipe (0 = vazia)
    private var boloInterno = ArrayList<Carta>()
    private var descarteInterno = ArrayList<Carta>()
    private val historico = ArrayList<Estado>()

    var reciclagens = 0
        private set

    var jogadas = 0
        private set

    val colunas: List<List<Posicao>>
        get() = colunasInternas

    val bolo: List<Carta>
        get() = boloInterno

    val descarte: List<Carta>
        get() = descarteInterno

    val topoDoDescarte: Carta?
        get() = descarteInterno.lastOrNull()

    /** Maior valor colocado na fundação do naipe (0 se está vazia). */
    fun fundacao(naipe: Naipe): Int = fundacoesInternas[naipe.ordinal]

    val ganhou: Boolean
        get() = fundacoesInternas.all { it == 13 }

    val podeDesfazer: Boolean
        get() = historico.isNotEmpty()

    init {
        val baralho = ArrayList(Baralho.embaralhado(random))
        colunasInternas = (0 until 7).map { i ->
            val coluna = ArrayList<Posicao>()
            for (k in 0..i) coluna.add(Posicao(baralho.removeAt(baralho.size - 1), k == i))
            coluna
        }
        boloInterno = ArrayList(baralho)
    }

    // ---------- jogadas ----------

    /** Vira cartas do bolo para o descarte. Com o bolo vazio, o descarte volta a ser o bolo. */
    fun comprar(): Resultado {
        if (ganhou) return erro("Você já ganhou.")
        if (boloInterno.isEmpty() && descarteInterno.isEmpty()) return erro("Não há cartas no bolo nem no descarte.")
        guardar()
        if (boloInterno.isEmpty()) {
            boloInterno = ArrayList(descarteInterno.reversed())
            descarteInterno = ArrayList()
            reciclagens++
            jogadas++
            return Resultado(true, "O descarte voltou para o bolo. Bolo com ${boloInterno.size} cartas.", null)
        }
        val quantas = minOf(cartasPorCompra, boloInterno.size)
        repeat(quantas) { descarteInterno.add(boloInterno.removeAt(boloInterno.size - 1)) }
        jogadas++
        val topo = descarteInterno.last()
        return Resultado(true, "Descarte: ${topo.nomeFalado}. Bolo com ${boloInterno.size} cartas.", topo)
    }

    /** Move as cartas da [origem] para o [destino], se a regra deixar. */
    fun mover(origem: Origem, destino: Destino): Resultado {
        if (ganhou) return erro("Você já ganhou.")
        val cartas = cartasDa(origem) ?: return erro("Não há essa carta para mover.")
        val primeira = cartas.first()

        if (destino is Destino.Fundacao) {
            if (cartas.size != 1) return erro("Só dá para mandar uma carta de cada vez para a fundação.")
            if (origem is Origem.Fundacao) return erro("Essa carta já está na fundação.")
            if (!cabeNaFundacao(primeira)) {
                return erro("${primeira.nomeFalado} ainda não cabe na fundação de ${primeira.naipe.nome}.")
            }
            guardar()
            val aviso = retirar(origem)
            fundacoesInternas[primeira.naipe.ordinal] = primeira.valor
            jogadas++
            return Resultado(true, "${primeira.nomeFalado} foi para a fundação.$aviso$parabens", primeira)
        }

        val d = (destino as Destino.Coluna).coluna
        if (origem is Origem.Coluna && origem.coluna == d) return erro("As cartas já estão nessa coluna.")
        if (!cabeNaColuna(primeira, d)) return erro(motivoDaColuna(primeira, d))
        guardar()
        val aviso = retirar(origem)
        for (carta in cartas) colunasInternas[d].add(Posicao(carta, true))
        jogadas++
        val quantas = if (cartas.size > 1) "${cartas.size} cartas, a partir de ${primeira.nomeFalado}, foram" else "${primeira.nomeFalado} foi"
        return Resultado(true, "$quantas para a coluna ${d + 1}.$aviso", primeira)
    }

    /** Desfaz a última jogada. */
    fun desfazer(): Resultado {
        val anterior = historico.removeLastOrNull() ?: return erro("Não há jogada para desfazer.")
        colunasInternas = anterior.colunas.map { ArrayList(it) }
        fundacoesInternas = anterior.fundacoes.toIntArray()
        boloInterno = ArrayList(anterior.bolo)
        descarteInterno = ArrayList(anterior.descarte)
        reciclagens = anterior.reciclagens
        jogadas++
        return Resultado(true, "Jogada desfeita.", null)
    }

    // ---------- ajuda ----------

    /** Jogadas úteis agora, escritas para serem lidas em voz alta. */
    fun jogadasPossiveis(): List<String> {
        val lista = ArrayList<String>()
        val topo = topoDoDescarte
        if (topo != null) {
            if (cabeNaFundacao(topo)) lista.add("Mandar ${topo.nomeFalado}, do descarte, para a fundação.")
            for (d in 0 until 7) {
                if (cabeNaColuna(topo, d)) lista.add("Levar ${topo.nomeFalado}, do descarte, para a coluna ${d + 1}.")
            }
        }
        for ((c, coluna) in colunasInternas.withIndex()) {
            val ultima = coluna.lastOrNull() ?: continue
            if (cabeNaFundacao(ultima.carta)) {
                lista.add("Mandar ${ultima.carta.nomeFalado}, da coluna ${c + 1}, para a fundação.")
            }
            for ((i, p) in coluna.withIndex()) {
                if (!p.paraCima) continue
                val revela = i > 0 && !coluna[i - 1].paraCima
                // Mover uma sequência que já está apoiada em outra carta de frente não ajuda em nada.
                if (!revela) continue
                for (d in 0 until 7) {
                    if (d != c && cabeNaColuna(p.carta, d)) {
                        lista.add("Levar ${p.carta.nomeFalado}, da coluna ${c + 1}, para a coluna ${d + 1}, e virar uma carta.")
                    }
                }
            }
        }
        if (lista.isEmpty() && (boloInterno.isNotEmpty() || descarteInterno.isNotEmpty())) {
            lista.add("Comprar do bolo.")
        }
        return lista
    }

    /** Verdadeiro quando nenhuma carta do bolo, do descarte ou da mesa tem para onde ir. */
    val semJogadas: Boolean
        get() {
            if (ganhou) return false
            if (jogadasPossiveis().any { !it.startsWith("Comprar") }) return false
            return (boloInterno + descarteInterno).none { carta ->
                cabeNaFundacao(carta) || (0 until 7).any { cabeNaColuna(carta, it) }
            }
        }

    /** Um resumo curto do estado, útil para testes. */
    fun descricao(): String =
        colunasInternas.joinToString("|") { c -> c.joinToString(",") { (if (it.paraCima) "" else "x") + it.carta.codigo } } +
            "#" + fundacoesInternas.joinToString(",") +
            "#" + boloInterno.joinToString(",") { it.codigo } +
            "#" + descarteInterno.joinToString(",") { it.codigo }

    // ---------- regras ----------

    private val parabens: String
        get() = if (fundacoesInternas.all { it == 13 }) " Parabéns! Você completou a paciência!" else ""

    private fun cabeNaFundacao(carta: Carta): Boolean = carta.valor == fundacoesInternas[carta.naipe.ordinal] + 1

    private fun cabeNaColuna(carta: Carta, coluna: Int): Boolean {
        val topo = colunasInternas[coluna].lastOrNull() ?: return carta.valor == 13
        return topo.paraCima && topo.carta.valor == carta.valor + 1 && topo.carta.naipe.vermelho != carta.naipe.vermelho
    }

    private fun motivoDaColuna(carta: Carta, coluna: Int): String {
        val topo = colunasInternas[coluna].lastOrNull()
            ?: return "Coluna ${coluna + 1} está vazia. Só um Rei pode ir para uma coluna vazia."
        return "${carta.nomeFalado} não cabe em cima de ${topo.carta.nomeFalado}. " +
            "É preciso uma carta de cor diferente e com um número a mais."
    }

    fun cartasDa(origem: Origem): List<Carta>? =
        when (origem) {
            is Origem.Descarte -> descarteInterno.lastOrNull()?.let { listOf(it) }
            is Origem.Fundacao -> {
                val valor = fundacoesInternas[origem.naipe.ordinal]
                if (valor == 0) null else listOf(Carta(valor, origem.naipe))
            }
            is Origem.Coluna -> {
                val coluna = colunasInternas.getOrNull(origem.coluna)
                if (coluna == null || origem.indice !in coluna.indices || !coluna[origem.indice].paraCima) {
                    null
                } else {
                    coluna.subList(origem.indice, coluna.size).map { it.carta }
                }
            }
        }

    /** Tira as cartas da origem; se uma carta de costas ficar à mostra, vira, e devolve o aviso. */
    private fun retirar(origem: Origem): String {
        when (origem) {
            is Origem.Descarte -> descarteInterno.removeAt(descarteInterno.size - 1)
            is Origem.Fundacao -> fundacoesInternas[origem.naipe.ordinal]--
            is Origem.Coluna -> {
                val coluna = colunasInternas[origem.coluna]
                while (coluna.size > origem.indice) coluna.removeAt(coluna.size - 1)
                val nova = coluna.lastOrNull()
                if (nova != null && !nova.paraCima) {
                    coluna[coluna.size - 1] = Posicao(nova.carta, true)
                    return " Você virou ${nova.carta.nomeFalado} na coluna ${origem.coluna + 1}."
                }
            }
        }
        return ""
    }

    private fun guardar() {
        historico.add(
            Estado(
                colunasInternas.map { ArrayList(it) },
                fundacoesInternas.toList(),
                ArrayList(boloInterno),
                ArrayList(descarteInterno),
                reciclagens
            )
        )
        if (historico.size > 300) historico.removeAt(0)
    }

    private fun erro(mensagem: String) = Resultado(false, mensagem, null)
}
