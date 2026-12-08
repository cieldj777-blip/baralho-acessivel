package br.cacheta.regras

enum class TipoJogo(val nome: String) {
    TRINCA("trinca"),
    SEQUENCIA("sequência")
}

/**
 * Regras de validação de um jogo da cacheta, como combinado:
 *
 * - Um jogo tem 3 cartas ou mais.
 * - Trinca: cartas do mesmo número, de naipes diferentes (no máximo 4, uma de cada naipe).
 * - Sequência: cartas seguidas do mesmo naipe. O ás vale antes do 2 e depois do rei,
 *   mas a sequência não "dá a volta" (rei, ás, 2 não vale).
 * - Cartas duplicadas (mesmo número e mesmo naipe) não valem.
 * - Na cacheta, o coringa é só a carta exata virada do bolo no começo da rodada. Ele pode
 *   substituir qualquer carta que falte em uma trinca ou em uma sequência.
 * - No pife não existe coringa: o parâmetro "coringa" é null e só valem trincas e sequências.
 */
object Regras {

    const val CARTAS_POR_JOGADOR = 9
    const val MINIMO_DO_JOGO = 3

    /** Diz se as cartas formam um jogo e de que tipo. Devolve null se não formarem. */
    fun classificar(cartas: List<Carta>, coringa: Carta?): TipoJogo? {
        val total = cartas.size
        if (total < MINIMO_DO_JOGO) return null

        val naturais = cartas.filter { it != coringa }
        if (total - naturais.size > 1) return null // só existe um coringa no baralho
        if (naturais.isEmpty()) return null

        if (ehTrinca(naturais, total)) return TipoJogo.TRINCA
        if (ehSequencia(naturais, total)) return TipoJogo.SEQUENCIA
        return null
    }

    fun ehJogoValido(cartas: List<Carta>, coringa: Carta?): Boolean =
        classificar(cartas, coringa) != null

    private fun ehTrinca(naturais: List<Carta>, total: Int): Boolean {
        if (total > 4) return false
        val mesmoNumero = naturais.map { it.valor }.toSet().size == 1
        val naipes = naturais.map { it.naipe }
        val naipesDiferentes = naipes.toSet().size == naipes.size
        return mesmoNumero && naipesDiferentes
    }

    private fun ehSequencia(naturais: List<Carta>, total: Int): Boolean {
        if (total > 13) return false
        if (naturais.map { it.naipe }.toSet().size != 1) return false

        // Tenta com o ás valendo 1 (antes do 2) e depois com o ás valendo 14 (depois do rei).
        for (asAlto in listOf(false, true)) {
            val limiteInferior = if (asAlto) 2 else 1
            val limiteSuperior = if (asAlto) 14 else 13

            val posicoes = naturais.map { if (it.valor == 1 && asAlto) 14 else it.valor }
            if (posicoes.toSet().size != posicoes.size) continue

            val menor = posicoes.minOrNull() ?: continue
            val maior = posicoes.maxOrNull() ?: continue
            if (menor < limiteInferior || maior > limiteSuperior) continue
            if (maior - menor + 1 > total) continue

            // Existe uma faixa de "total" posições, dentro dos limites, que contém todas as naturais?
            val inicioMinimo = maxOf(limiteInferior, maior - total + 1)
            val inicioMaximo = minOf(menor, limiteSuperior - total + 1)
            if (inicioMinimo <= inicioMaximo) return true
        }
        return false
    }
}
