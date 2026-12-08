package br.cacheta.regras

/**
 * O adversário controlado pelo aplicativo.
 *
 * Em cada vez ele: compra do bolo (ou pega o descarte, se a carta o ajudar a formar jogo),
 * baixa os jogos que conseguir formar e descarta a carta que menos serve.
 */
object Computador {

    /** Joga a vez inteira do jogador atual e devolve as frases a narrar, na ordem. */
    fun jogarVez(partida: Partida): List<String> {
        val falas = mutableListOf<String>()
        val jogador = partida.vezDe

        // 1. Comprar do bolo ou pegar o descarte.
        val topo = partida.topoDoDescarte
        val querDescarte = topo != null && ajudaPegar(jogador.mao, topo, partida.coringa)
        var compra = if (querDescarte) partida.pegarDescarte() else partida.comprarDoBolo()
        if (!compra.ok) {
            compra = if (querDescarte) partida.comprarDoBolo() else partida.pegarDescarte()
        }
        if (!compra.ok) {
            falas += compra.mensagem
            return falas
        }
        falas += compra.mensagem

        // 2. Baixar os jogos do melhor plano.
        for (jogo in melhorPlano(jogador.mao.toList(), partida.coringa)) {
            val baixa = partida.baixarJogo(jogo)
            falas += baixa.mensagem
            if (!baixa.ok || partida.vencedor != null) return falas
        }

        // 3. Descartar.
        val carta = escolherDescarte(jogador.mao, partida.coringa)
        falas += partida.descartar(carta).mensagem
        return falas
    }

    private fun ajudaPegar(mao: List<Carta>, topo: Carta, coringa: Carta?): Boolean =
        melhorPlano(mao + topo, coringa).any { jogo -> topo in jogo }

    /**
     * Divide as cartas em jogos que não se misturam, cobrindo o maior número possível de cartas.
     * As cartas que sobram ficam de fora.
     */
    fun melhorPlano(cartas: List<Carta>, coringa: Carta?): List<List<Carta>> {
        val n = cartas.size
        if (n < Regras.MINIMO_DO_JOGO || n > 12) return emptyList()

        // Todas as combinações de cartas que formam um jogo válido (como máscaras de bits).
        val jogos = mutableListOf<Int>()
        for (mascara in 1 until (1 shl n)) {
            if (Integer.bitCount(mascara) < Regras.MINIMO_DO_JOGO) continue
            val escolhidas = cartas.filterIndexed { i, _ -> mascara and (1 shl i) != 0 }
            if (Regras.ehJogoValido(escolhidas, coringa)) jogos += mascara
        }
        if (jogos.isEmpty()) return emptyList()

        val todas = (1 shl n) - 1
        val memoria = HashMap<Int, Int>()

        // Maior número de cartas que ainda dá para cobrir, dado o que já foi decidido.
        fun cobertura(decididas: Int): Int {
            if (decididas == todas) return 0
            memoria[decididas]?.let { return it }
            val primeira = Integer.numberOfTrailingZeros(decididas.inv())
            val bit = 1 shl primeira
            var melhor = cobertura(decididas or bit) // deixa essa carta de fora
            for (jogo in jogos) {
                if (jogo and bit != 0 && jogo and decididas == 0) {
                    val valor = Integer.bitCount(jogo) + cobertura(decididas or jogo)
                    if (valor > melhor) melhor = valor
                }
            }
            memoria[decididas] = melhor
            return melhor
        }

        val plano = mutableListOf<List<Carta>>()
        var decididas = 0
        while (decididas != todas) {
            val primeira = Integer.numberOfTrailingZeros(decididas.inv())
            val bit = 1 shl primeira
            val alvo = cobertura(decididas)
            if (cobertura(decididas or bit) == alvo) {
                decididas = decididas or bit
                continue
            }
            val jogo = jogos.first {
                it and bit != 0 && it and decididas == 0 &&
                    Integer.bitCount(it) + cobertura(decididas or it) == alvo
            }
            plano += cartas.filterIndexed { i, _ -> jogo and (1 shl i) != 0 }
            decididas = decididas or jogo
        }
        return plano
    }

    /** Escolhe a carta que menos ajuda a formar jogos. O coringa nunca é descartado se houver outra. */
    private fun escolherDescarte(mao: List<Carta>, coringa: Carta?): Carta {
        val candidatas = mao.filter { it != coringa }.ifEmpty { mao }
        return candidatas.minWithOrNull(
            compareBy<Carta> { utilidade(it, mao) }.thenByDescending { it.valor }
        ) ?: mao.first()
    }

    private fun utilidade(carta: Carta, mao: List<Carta>): Int {
        var pontos = 0
        for (outra in mao) {
            if (outra == carta) continue
            if (outra.valor == carta.valor && outra.naipe != carta.naipe) pontos += 2
            if (outra.naipe == carta.naipe) {
                val distancia = distanciaNaSequencia(carta.valor, outra.valor)
                if (distancia == 1) pontos += 2 else if (distancia == 2) pontos += 1
            }
        }
        return pontos
    }

    /** Distância entre dois valores numa sequência, contando o ás como 1 e também como depois do rei. */
    private fun distanciaNaSequencia(a: Int, b: Int): Int {
        val direta = Math.abs(a - b)
        val comAsAlto = Math.abs((if (a == 1) 14 else a) - (if (b == 1) 14 else b))
        return minOf(direta, comAsAlto)
    }
}
