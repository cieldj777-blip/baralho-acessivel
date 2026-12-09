package br.cacheta.regras

/** O que um jogador pede para fazer na sua vez. */
sealed class Acao {
    object Comprar : Acao()
    object Pegar : Acao()
    class Baixar(val cartas: List<Carta>) : Acao()
    class Descartar(val carta: Carta) : Acao()

    /** Nome da ação nas mensagens entre os celulares. */
    fun tipo(): String =
        when (this) {
            is Comprar -> "COMPRAR"
            is Pegar -> "PEGAR"
            is Baixar -> "BAIXAR"
            is Descartar -> "DESCARTAR"
        }

    fun argumentos(): String =
        when (this) {
            is Baixar -> cartas.joinToString(",") { it.codigo }
            is Descartar -> carta.codigo
            else -> ""
        }

    companion object {
        /** Monta a ação a partir do que chegou pelo Bluetooth. Devolve null se estiver quebrado. */
        fun decodificar(tipo: String, argumentos: String): Acao? =
            try {
                when (tipo) {
                    "COMPRAR" -> Comprar
                    "PEGAR" -> Pegar
                    "BAIXAR" -> Baixar(argumentos.split(",").filter { it.isNotEmpty() }.map { Carta.deCodigo(it) })
                    "DESCARTAR" -> Descartar(Carta.deCodigo(argumentos))
                    else -> null
                }
            } catch (e: Exception) {
                null
            }
    }
}

/**
 * O que um jogador recebe depois de uma jogada.
 *
 * @param ok falso quando a ação foi recusada (só quem pediu recebe, com o motivo em [fala]).
 * @param fala o que a voz do jogo deve narrar para esse jogador.
 * @param foco onde levar o foco do TalkBack depois da fala: "mao", "status", "nenhum" ou "carta:CÓDIGO".
 * @param visao o estado da partida do ponto de vista desse jogador.
 */
class Entrega(val ok: Boolean, val fala: String, val foco: String, val visao: VisaoDoJogo)

/**
 * Quem manda na partida: executa a ação de um jogador e diz o que cada um deve ver e ouvir.
 * Fica no celular de quem criou a sala (ou no único celular, no jogo contra o computador).
 */
class MesaDeJogo(val partida: Partida) {

    private val total: Int
        get() = partida.jogadores.size

    /** A frase de abertura, sem dizer de quem é a vez. */
    fun abertura(): String {
        val coringa = partida.coringa
        val inicio = if (coringa != null) {
            "Nova partida de cacheta. O coringa é ${coringa.nomeFalado}."
        } else {
            "Nova partida de pife. Não há coringa."
        }
        return "$inicio Você recebeu ${Regras.CARTAS_POR_JOGADOR} cartas."
    }

    /** O que cada jogador recebe quando a partida começa. */
    fun inicio(): Map<Int, Entrega> {
        val entregas = LinkedHashMap<Int, Entrega>()
        for (i in 0 until total) {
            val vez = if (i == partida.jogadorDaVez) {
                " Sua vez. Compre do bolo ou pegue o descarte."
            } else {
                " Vez de ${partida.vezDe.nome}."
            }
            entregas[i] = Entrega(true, abertura() + vez, "mao", partida.visaoPara(i))
        }
        return entregas
    }

    /**
     * Executa a [acao] do jogador [indice]. Se a ação for recusada, só ele recebe o aviso.
     * Se der certo, todos recebem a narração e o estado novo.
     *
     * @param anunciarVez diz de quem é a vez depois que ela passa. No jogo contra o computador
     * quem narra isso é a própria tela, junto com as jogadas do computador.
     */
    fun executar(indice: Int, acao: Acao, anunciarVez: Boolean = true): Map<Int, Entrega> {
        val p = partida
        if (p.terminada) return aviso(indice, "A partida já terminou.")
        if (p.jogadorDaVez != indice) {
            return aviso(indice, "Ainda não é a sua vez. Vez de ${p.vezDe.nome}.")
        }

        val autor = p.jogadores[indice].nome
        val resultado = when (acao) {
            is Acao.Comprar -> p.comprarDoBolo()
            is Acao.Pegar -> p.pegarDescarte()
            is Acao.Baixar -> p.baixarJogo(acao.cartas)
            is Acao.Descartar -> p.descartar(acao.carta)
        }
        if (!resultado.ok) return aviso(indice, resultado.mensagem)

        // Quem jogou ouve "Você"; os outros ouvem o nome. A carta comprada do bolo só quem comprou vê.
        val falaDoAutor = when (acao) {
            is Acao.Comprar -> "Você comprou do bolo: ${resultado.carta?.nomeFalado ?: "uma carta"}."
            else -> resultado.mensagem.replace(autor, "Você")
        }
        val focoDoAutor = when (acao) {
            is Acao.Comprar, is Acao.Pegar -> resultado.carta?.let { "carta:${it.codigo}" } ?: "mao"
            else -> "mao"
        }

        val fim = p.terminada
        val vezPassou = !fim && p.jogadorDaVez != indice
        val entregas = LinkedHashMap<Int, Entrega>()
        for (i in 0 until total) {
            var fala = if (i == indice) falaDoAutor else resultado.mensagem
            if (anunciarVez && vezPassou) {
                fala += if (i == p.jogadorDaVez) {
                    " Sua vez. Compre do bolo ou pegue o descarte."
                } else {
                    " Vez de ${p.vezDe.nome}."
                }
            }
            val foco = when {
                fim -> "status"
                i == indice -> focoDoAutor
                else -> "nenhum"
            }
            entregas[i] = Entrega(true, fala, foco, p.visaoPara(i))
        }
        return entregas
    }

    /** Termina a partida sem vencedor, avisando a todos o motivo. */
    fun encerrarComEmpate(motivo: String): Map<Int, Entrega> {
        partida.declararEmpate()
        val entregas = LinkedHashMap<Int, Entrega>()
        for (i in 0 until total) {
            entregas[i] = Entrega(true, motivo, "status", partida.visaoPara(i))
        }
        return entregas
    }

    private fun aviso(indice: Int, texto: String): Map<Int, Entrega> =
        mapOf(indice to Entrega(false, texto, "nenhum", partida.visaoPara(indice)))
}
