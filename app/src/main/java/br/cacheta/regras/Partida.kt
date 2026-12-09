package br.cacheta.regras

import kotlin.random.Random

/** Etapa da vez: primeiro compra (ou pega o descarte), depois baixa jogos e descarta. */
enum class Fase { COMPRAR, JOGAR }

/** Resposta de cada ação. "mensagem" pode ser falada pela voz do jogo. */
class Resultado(val ok: Boolean, val mensagem: String, val carta: Carta? = null)

class Jogador(val nome: String) {
    val mao: MutableList<Carta> = mutableListOf()
    val jogosNaMesa: MutableList<List<Carta>> = mutableListOf()
}

/**
 * Uma partida de cacheta (de 2 a 5 jogadores).
 *
 * Fluxo da vez, como combinado:
 * 1. Comprar do bolo ou pegar a carta descartada pelo jogador anterior.
 * 2. Baixar quantos jogos quiser (cada jogo é validado pelas regras).
 * 3. Descartar uma carta, e a vez passa. Quem ficar com só uma carta na mão
 *    (ou nenhuma) ganha na hora, sem precisar descartar.
 *
 * Ainda não combinado (decisões provisórias, fáceis de mudar):
 * - Se o bolo acabar, o descarte (menos a carta de cima) é embaralhado e vira o novo bolo.
 * - Não é possível encaixar cartas em jogos já baixados.
 */
class Partida(
    nomes: List<String>,
    quemComeca: Int = 0,
    private val random: Random = Random.Default,
    private val indiceHumano: Int = 0,
    comCoringa: Boolean = true
) {
    val jogadores: List<Jogador>

    /** A carta virada que vale como coringa. É null no pife, que não tem coringa. */
    val coringa: Carta?

    private val bolo: MutableList<Carta>
    private val descarte: MutableList<Carta> = mutableListOf()

    var jogadorDaVez: Int = 0
        private set

    var fase: Fase = Fase.COMPRAR
        private set

    var vencedor: Jogador? = null
        private set

    /** Verdadeiro se a partida terminou sem vencedor (por exemplo, acabaram as cartas ou alguém saiu). */
    var empatada: Boolean = false
        private set

    val terminada: Boolean
        get() = vencedor != null || empatada

    fun declararEmpate() {
        if (vencedor == null) empatada = true
    }

    init {
        require(nomes.size in 2..5) { "A cacheta é jogada por 2 a 5 pessoas." }
        require(quemComeca in nomes.indices) { "Jogador inicial inválido." }

        val baralho = Baralho.embaralhado(random)
        jogadores = nomes.map { Jogador(it) }

        repeat(Regras.CARTAS_POR_JOGADOR) {
            for (jogador in jogadores) {
                jogador.mao.add(baralho.removeAt(baralho.lastIndex))
            }
        }

        // Depois de distribuir, vira-se a primeira carta do bolo: ela é o coringa.
        // Provisório: depois de virada, a carta volta para uma posição qualquer do bolo,
        // para que alguém possa comprá-la e ficar com o coringa na mão.
        coringa = if (comCoringa) {
            val virada = baralho.removeAt(baralho.lastIndex)
            baralho.add(random.nextInt(baralho.size + 1), virada)
            virada
        } else {
            null
        }
        bolo = baralho
        jogadorDaVez = quemComeca
    }

    val vezDe: Jogador
        get() = jogadores[jogadorDaVez]

    val topoDoDescarte: Carta?
        get() = descarte.lastOrNull()

    val cartasNoBolo: Int
        get() = bolo.size

    val cartasNoDescarte: Int
        get() = descarte.size

    /** Mão organizada por naipe e depois por número, para leitura mais fácil. */
    fun maoOrdenada(jogador: Jogador): List<Carta> =
        jogador.mao.sortedWith(compareBy({ it.naipe.ordinal }, { it.valor }))

    /**
     * O que o jogador [indice] pode ver da partida: tudo que está na mesa, mas só a própria mão.
     * É isso que cada celular recebe no jogo em rede.
     */
    fun visaoPara(indice: Int): VisaoDoJogo =
        VisaoDoJogo(
            comCoringa = coringa != null,
            coringa = coringa,
            meuIndice = indice,
            nomes = jogadores.map { it.nome },
            vezDe = jogadorDaVez,
            fase = fase,
            vencedor = vencedor?.let { jogadores.indexOf(it) } ?: -1,
            empate = empatada,
            quantidadeNaMao = jogadores.map { it.mao.size },
            descarte = topoDoDescarte,
            cartasNoBolo = cartasNoBolo,
            minhaMao = maoOrdenada(jogadores[indice]),
            jogosNaMesa = jogadores.map { jogador -> jogador.jogosNaMesa.map { it.toList() } }
        )

    fun comprarDoBolo(): Resultado {
        impedimento(Fase.COMPRAR)?.let { return it }

        if (bolo.isEmpty()) reabastecerBolo()
        if (bolo.isEmpty()) {
            if (descarte.isEmpty()) {
                declararEmpate()
                return erro("Não há mais cartas para continuar. A partida terminou empatada.")
            }
            return erro("O bolo acabou. Pegue o descarte.")
        }

        val carta = bolo.removeAt(bolo.lastIndex)
        vezDe.mao.add(carta)
        fase = Fase.JOGAR
        // A carta comprada do bolo só é revelada para quem joga com ela na mão.
        val texto = if (jogadorDaVez == indiceHumano) {
            "${vezDe.nome} comprou do bolo: ${carta.nomeFalado}."
        } else {
            "${vezDe.nome} comprou do bolo."
        }
        return ok(texto, carta)
    }

    fun pegarDescarte(): Resultado {
        impedimento(Fase.COMPRAR)?.let { return it }

        if (descarte.isEmpty()) return erro("Ainda não há carta descartada.")

        val carta = descarte.removeAt(descarte.lastIndex)
        vezDe.mao.add(carta)
        fase = Fase.JOGAR
        return ok("${vezDe.nome} pegou o descarte: ${carta.nomeFalado}.", carta)
    }

    fun baixarJogo(cartas: List<Carta>): Resultado {
        impedimento(Fase.JOGAR)?.let { return it }

        val jogador = vezDe
        if (cartas.toSet().size != cartas.size) return erro("Há cartas repetidas na seleção.")
        if (!jogador.mao.containsAll(cartas)) return erro("Alguma dessas cartas não está na mão.")

        val tipo = Regras.classificar(cartas, coringa)
            ?: return erro("Essas cartas não formam um jogo.")

        jogador.mao.removeAll(cartas)
        jogador.jogosNaMesa.add(cartas.toList())

        val nomes = cartas.joinToString(", ") { it.nomeFalado }
        var mensagem = "${jogador.nome} baixou ${tipoComoTexto(tipo)}: $nomes."
        if (verificarVitoria(jogador)) {
            mensagem += " ${jogador.nome} ficou com ${textoDeCartasNaMao(jogador)} e bateu! Ganhou a partida."
        }
        return ok(mensagem)
    }

    fun descartar(carta: Carta): Resultado {
        impedimento(Fase.JOGAR)?.let { return it }

        val jogador = vezDe
        if (!jogador.mao.remove(carta)) return erro("Essa carta não está na mão.")

        descarte.add(carta)
        var mensagem = "${jogador.nome} descartou ${carta.nomeFalado}."

        if (verificarVitoria(jogador)) {
            mensagem += " ${jogador.nome} ficou com ${textoDeCartasNaMao(jogador)} e bateu! Ganhou a partida."
            return ok(mensagem, carta)
        }

        jogadorDaVez = (jogadorDaVez + 1) % jogadores.size
        fase = Fase.COMPRAR
        return ok(mensagem, carta)
    }

    // ---- apoio interno ----

    private fun tipoComoTexto(tipo: TipoJogo): String = tipo.nome

    private fun textoDeCartasNaMao(jogador: Jogador): String =
        if (jogador.mao.isEmpty()) "nenhuma carta" else "só uma carta"

    /** Quem fica com no máximo uma carta na mão ganha na hora. */
    private fun verificarVitoria(jogador: Jogador): Boolean {
        if (jogador.mao.size <= 1) {
            vencedor = jogador
            return true
        }
        return false
    }

    private fun reabastecerBolo() {
        if (descarte.size <= 1) return
        val topo = descarte.removeAt(descarte.lastIndex)
        bolo.addAll(descarte.shuffled(random))
        descarte.clear()
        descarte.add(topo)
    }

    private fun impedimento(faseEsperada: Fase): Resultado? {
        if (terminada) return erro("A partida já terminou.")
        if (fase != faseEsperada) {
            return if (faseEsperada == Fase.COMPRAR) {
                erro("Agora é hora de baixar jogos ou descartar, e não de comprar.")
            } else {
                erro("Primeiro é preciso comprar uma carta do bolo ou pegar o descarte.")
            }
        }
        return null
    }

    private fun ok(mensagem: String, carta: Carta? = null) = Resultado(true, mensagem, carta)

    private fun erro(mensagem: String) = Resultado(false, mensagem)
}
