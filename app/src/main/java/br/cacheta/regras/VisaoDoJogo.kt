package br.cacheta.regras

/**
 * Tudo o que um jogador pode ver da partida: a mesa inteira, mas só a própria mão.
 * No jogo em rede, o celular de quem criou a sala monta uma visão para cada jogador
 * e manda pelo Bluetooth. A tela só sabe desenhar uma visão.
 */
data class VisaoDoJogo(
    val comCoringa: Boolean,
    val coringa: Carta?,
    val meuIndice: Int,
    val nomes: List<String>,
    val vezDe: Int,
    val fase: Fase,
    /** Posição de quem ganhou, ou -1 se ninguém ganhou. */
    val vencedor: Int,
    val empate: Boolean,
    val quantidadeNaMao: List<Int>,
    val descarte: Carta?,
    val cartasNoBolo: Int,
    val minhaMao: List<Carta>,
    /** Para cada jogador, os jogos que ele baixou (cada jogo é uma lista de cartas). */
    val jogosNaMesa: List<List<List<Carta>>>
) {
    val fimDeJogo: Boolean
        get() = vencedor >= 0 || empate

    val suaVez: Boolean
        get() = !fimDeJogo && vezDe == meuIndice

    /** Transforma a visão em uma linha de texto, para mandar pelo Bluetooth. */
    fun codificar(): String =
        listOf(
            if (comCoringa) "1" else "0",
            coringa?.codigo ?: "-",
            meuIndice.toString(),
            vezDe.toString(),
            if (fase == Fase.COMPRAR) "C" else "J",
            if (empate) "E" else if (vencedor >= 0) "V$vencedor" else "N",
            nomes.joinToString(","),
            quantidadeNaMao.joinToString(","),
            descarte?.codigo ?: "-",
            cartasNoBolo.toString(),
            minhaMao.joinToString(",") { it.codigo },
            jogosNaMesa.joinToString("/") { jogosDoJogador ->
                jogosDoJogador.joinToString(";") { jogo -> jogo.joinToString(",") { it.codigo } }
            }
        ).joinToString("#")

    companion object {
        /** Faz o caminho contrário de [codificar]. Devolve null se o texto estiver quebrado. */
        fun decodificar(texto: String): VisaoDoJogo? {
            return try {
                val campos = texto.split("#")
                if (campos.size != 12) return null

                fun cartas(lista: String): List<Carta> =
                    if (lista.isEmpty()) emptyList() else lista.split(",").map { Carta.deCodigo(it) }

                val fim = campos[5]
                VisaoDoJogo(
                    comCoringa = campos[0] == "1",
                    coringa = if (campos[1] == "-") null else Carta.deCodigo(campos[1]),
                    meuIndice = campos[2].toInt(),
                    nomes = campos[6].split(","),
                    vezDe = campos[3].toInt(),
                    fase = if (campos[4] == "C") Fase.COMPRAR else Fase.JOGAR,
                    vencedor = if (fim.startsWith("V")) fim.substring(1).toInt() else -1,
                    empate = fim == "E",
                    quantidadeNaMao = campos[7].split(",").map { it.toInt() },
                    descarte = if (campos[8] == "-") null else Carta.deCodigo(campos[8]),
                    cartasNoBolo = campos[9].toInt(),
                    minhaMao = cartas(campos[10]),
                    jogosNaMesa = campos[11].split("/").map { jogosDoJogador ->
                        if (jogosDoJogador.isEmpty()) emptyList() else jogosDoJogador.split(";").map { cartas(it) }
                    }
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}
