package br.cacheta.rede

/**
 * As mensagens trocadas entre os celulares: uma linha de texto por mensagem.
 *
 * - OLA|nome            o amigo se apresenta ao anfitrião
 * - SALA|nome;nome;...  o anfitrião informa quem está na sala (o primeiro é ele)
 * - MSG|de|texto        mensagem de teste, repassada pelo anfitrião a todos
 * - CHEIA               o anfitrião avisa que a sala já está cheia
 */
object Protocolo {

    const val MAXIMO_DE_AMIGOS = 3 // com o anfitrião, o jogo tem até 4 pessoas

    fun limpar(texto: String, maximo: Int = 30): String =
        texto
            .replace("|", " ")
            .replace(";", " ")
            .replace("\n", " ")
            .replace("\r", " ")
            .trim()
            .take(maximo)
            .trim()

    /** Nomes de jogador também não podem ter os separadores usados dentro do jogo (vírgula, #, /, ~). */
    fun limparNome(texto: String): String =
        limpar(texto.replace(",", " ").replace("#", " ").replace("/", " ").replace("~", " "))

    fun ola(nome: String): String = "OLA|${limparNome(nome)}"

    /** Pedido de jogada de um amigo para o anfitrião: ACAO|tipo|argumentos. */
    fun acao(tipo: String, argumentos: String): String = "ACAO|$tipo|$argumentos"

    /** Resposta do anfitrião a um jogador: JOGADA|fala|foco|visão (ou INICIO|... na primeira). */
    fun jogada(comando: String, fala: String, foco: String, visao: String): String =
        "$comando|${limpar(fala, 600)}|${limpar(foco, 40)}|$visao"

    /** Como [partes], mas com até [limite] pedaços. */
    fun partes(linha: String, limite: Int): List<String> = linha.split("|", limit = limite)

    fun sala(nomes: List<String>): String = "SALA|" + nomes.joinToString(";")

    fun mensagem(de: String, texto: String): String = "MSG|${limpar(de)}|${limpar(texto, 200)}"

    const val CHEIA = "CHEIA"

    /** Separa uma linha em até três partes: comando, primeiro campo e o resto. */
    fun partes(linha: String): List<String> = linha.split("|", limit = 3)

    fun nomesDaSala(corpo: String): List<String> =
        corpo.split(";").map { it.trim() }.filter { it.isNotEmpty() }

    /** Evita dois jogadores com o mesmo nome na sala. */
    fun nomeUnico(desejado: String, jaUsados: List<String>): String {
        val base = limparNome(desejado).ifEmpty { "Amigo" }
        if (base !in jaUsados) return base
        var numero = 2
        while ("$base $numero" in jaUsados) numero++
        return "$base $numero"
    }
}
