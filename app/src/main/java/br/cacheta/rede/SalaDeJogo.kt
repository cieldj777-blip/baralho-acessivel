package br.cacheta.rede

/** O que a tela precisa de uma sala de jogo, seja por Bluetooth ou pela internet. */
interface SalaDeJogo {
    val souAnfitriao: Boolean

    /** Nomes na sala, o do anfitrião primeiro; é a ordem dos jogadores na partida. */
    fun jogadores(): List<String>

    fun enviarMensagem(texto: String)

    /** Anfitrião: manda uma linha só para o amigo com esse nome. */
    fun enviarPara(nome: String, linha: String)

    /** Amigo: pede uma jogada ao anfitrião. */
    fun enviarAcao(tipo: String, argumentos: String)

    /** Durante a partida ninguém novo entra na sala. */
    fun fecharEntrada()

    fun abrirEntrada()

    fun encerrar()
}
