package br.cacheta.regras

import kotlin.random.Random

/** Os quatro naipes do baralho. O texto em "nome" é o que será falado. */
enum class Naipe(val nome: String, val letra: Char) {
    PAUS("paus", 'P'),
    OUROS("ouros", 'O'),
    COPAS("copas", 'C'),
    ESPADAS("espadas", 'E')
}

/**
 * Uma carta do baralho de 52 cartas.
 * Valores: 1 = Ás, 2 a 10, 11 = Valete, 12 = Dama, 13 = Rei.
 */
data class Carta(val valor: Int, val naipe: Naipe) {

    init {
        require(valor in 1..13) { "Valor de carta inválido: $valor" }
    }

    /** Nome para o TalkBack e para a voz do jogo, por exemplo "Sete de paus". */
    val nomeFalado: String
        get() = "${nomeDoValor(valor)} de ${naipe.nome}"

    /** Código curto para trocar cartas entre os celulares, por exemplo "7P" (sete de paus) ou "13O". */
    val codigo: String
        get() = "$valor${naipe.letra}"

    companion object {
        /** Faz o caminho contrário de [codigo]. Lança exceção se o texto não for um código de carta. */
        fun deCodigo(texto: String): Carta {
            val naipe = Naipe.values().first { it.letra == texto.last() }
            return Carta(texto.dropLast(1).toInt(), naipe)
        }

        fun nomeDoValor(valor: Int): String = when (valor) {
            1 -> "Ás"
            2 -> "Dois"
            3 -> "Três"
            4 -> "Quatro"
            5 -> "Cinco"
            6 -> "Seis"
            7 -> "Sete"
            8 -> "Oito"
            9 -> "Nove"
            10 -> "Dez"
            11 -> "Valete"
            12 -> "Dama"
            13 -> "Rei"
            else -> "Carta"
        }
    }
}

object Baralho {

    /** Baralho completo e em ordem, sem coringas de fábrica (a cacheta escolhe o coringa a cada rodada). */
    fun novo(): List<Carta> =
        Naipe.values().flatMap { naipe ->
            (1..13).map { valor -> Carta(valor, naipe) }
        }

    fun embaralhado(random: Random = Random.Default): MutableList<Carta> =
        novo().shuffled(random).toMutableList()
}
