package br.cacheta.rede

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.random.Random

/** Endereço do banco de dados do Firebase usado pelo jogo online. */
object Online {
    const val URL_DO_BANCO = "https://joguinho-69562-default-rtdb.firebaseio.com"
}

/**
 * Sala de jogo pela internet, usando o Realtime Database do Firebase só como caixa de correio.
 *
 * Funciona igual à sala Bluetooth: o anfitrião manda na partida e os amigos só falam com ele.
 * Cada pessoa tem uma caixa de entrada em salas/CÓDIGO/caixas/NOME; quem manda uma mensagem
 * grava uma linha ali, e quem é dono da caixa recebe na hora (acompanhando o banco) e apaga.
 *
 * Para saber quem caiu, todos mandam um sinal "BATE" a cada poucos segundos.
 *
 * As linhas são as mesmas do Bluetooth. Do amigo para o anfitrião ganham na frente o
 * código da pessoa: "código|COMANDO|resto".
 *
 * Todos os avisos para o [SalaBluetooth.Ouvinte] chegam na thread principal.
 */
class SalaOnline(
    private val urlBase: String,
    meuNome: String,
    private val ouvinte: SalaBluetooth.Ouvinte,
    private val registro: (String) -> Unit = {}
) : SalaDeJogo {

    private class Amigo(val sid: String) {
        @Volatile
        var nome: String = ""

        @Volatile
        var visto: Long = System.currentTimeMillis()

        /** Passou um tempo sem sinal; esperamos a pessoa voltar em vez de tirá-la da sala. */
        @Volatile
        var ausente = false
    }

    private val principal = Handler(Looper.getMainLooper())
    private val escritor = Executors.newSingleThreadExecutor()
    private val meuNome: String = Protocolo.limparNome(meuNome).ifEmpty { "Jogador" }
    private val meuSid: String = gerarTexto(8)

    private val amigos = ArrayList<Amigo>() // só no anfitrião

    @Volatile
    private var encerrado = false

    @Volatile
    private var entradaFechada = false

    @Volatile
    private var entrou = false

    @Volatile
    private var ultimoSinalDoAnfitriao = 0L

    @Volatile
    private var conexaoAberta: HttpURLConnection? = null

    /** O aplicativo está em segundo plano neste aparelho (a pessoa foi para outro app). */
    @Volatile
    private var emSegundoPlano = false

    @Volatile
    private var anfitriaoAusente = false

    private val jaVistas = LinkedHashSet<String>()

    override var souAnfitriao = false
        private set

    var codigo: String = ""
        private set

    // ---------- anfitrião ----------

    /** Cria a sala em segundo plano; o aviso chega em [SalaBluetooth.Ouvinte.aoCriarSalaOnline]. */
    fun criar(): Boolean {
        souAnfitriao = true
        Thread {
            try {
                var escolhido = ""
                for (tentativa in 1..6) {
                    val candidato = gerarTexto(5, ALFABETO_DO_CODIGO)
                    val (status, corpo) = http("GET", "salas/$candidato/anfitriao")
                    if (status == 200 && corpo.trim() == "null") {
                        escolhido = candidato
                        break
                    }
                    if (status != 200) throw IllegalStateException("O banco respondeu com o erro $status.")
                }
                if (escolhido.isEmpty()) throw IllegalStateException("Não achei um código livre.")
                val (status, _) = http("PUT", "salas/$escolhido/anfitriao", JSONObject.quote(meuNome))
                if (status != 200) throw IllegalStateException("O banco recusou criar a sala (erro $status).")
                codigo = escolhido
                anotar("sala online criada: $escolhido")
                escutar(CAIXA_DO_ANFITRIAO)
                vigiar()
                principal.post {
                    ouvinte.aoCriarSalaOnline(escolhido)
                    ouvinte.aoMudarJogadores(nomesDosJogadores())
                }
            } catch (e: Exception) {
                anotar("erro ao criar a sala online: $e")
                avisarFalha("Não foi possível criar a sala online. Confira a internet. ${e.message ?: ""}".trim())
            }
        }.start()
        return true
    }

    private fun tratarNoAnfitriao(linha: String) {
        val p = linha.split("|", limit = 3)
        if (p.size < 2) return
        val sid = p[0]
        val comando = p[1]
        val resto = p.getOrElse(2) { "" }

        if (comando == "OLA") {
            if (copiaDosAmigos().any { it.sid == sid }) return
            val amigo = Amigo(sid)
            val entrada = synchronized(amigos) {
                if (entradaFechada || amigos.size >= Protocolo.MAXIMO_DE_AMIGOS) {
                    false
                } else {
                    val usados = listOf(meuNome) + amigos.map { it.nome }
                    amigo.nome = Protocolo.nomeUnico(resto, usados)
                    amigos.add(amigo)
                    true
                }
            }
            if (!entrada) {
                enviarLinha(sid, Protocolo.CHEIA)
                return
            }
            avisar("${amigo.nome} entrou na sala.")
            transmitirJogadores()
            return
        }

        val amigo = copiaDosAmigos().firstOrNull { it.sid == sid }
        if (amigo == null) {
            // Já foi tirado da sala por ficar muito tempo fora: avisa para não ficar esperando à toa.
            if (comando == "BATE" || comando == "ACAO") enviarLinha(sid, FORA)
            return
        }
        amigo.visto = System.currentTimeMillis()
        if (amigo.ausente) {
            amigo.ausente = false
            avisar("${amigo.nome} voltou.")
        }
        when (comando) {
            "BATE" -> {}

            "SAIR" -> removerAmigo(amigo)

            "MSG" -> {
                principal.post { ouvinte.aoReceberMensagem(amigo.nome, resto) }
                val repasse = Protocolo.mensagem(amigo.nome, resto)
                for (outro in copiaDosAmigos()) {
                    if (outro !== amigo) enviarLinha(outro.sid, repasse)
                }
            }

            "ACAO" -> {
                val a = resto.split("|", limit = 2)
                if (a.size == 2) principal.post { ouvinte.aoReceberAcao(amigo.nome, a[0], a[1]) }
            }
        }
    }

    private fun removerAmigo(amigo: Amigo) {
        val estava = synchronized(amigos) { amigos.remove(amigo) }
        if (estava && !encerrado) {
            avisar("${amigo.nome} saiu da sala.")
            transmitirJogadores()
        }
    }

    private fun copiaDosAmigos(): List<Amigo> = synchronized(amigos) { ArrayList(amigos) }

    private fun nomesDosJogadores(): List<String> =
        listOf(meuNome) + copiaDosAmigos().map { it.nome }.filter { it.isNotEmpty() }

    private fun transmitirJogadores() {
        val nomes = nomesDosJogadores()
        val linha = Protocolo.sala(nomes)
        for (amigo in copiaDosAmigos()) enviarLinha(amigo.sid, linha)
        principal.post { ouvinte.aoMudarJogadores(nomes) }
    }

    override fun jogadores(): List<String> = nomesDosJogadores()

    override fun fecharEntrada() {
        entradaFechada = true
    }

    override fun abrirEntrada() {
        entradaFechada = false
    }

    // ---------- amigo ----------

    /** Entra na sala com esse código, em segundo plano. */
    fun entrarPorCodigo(codigoDigitado: String) {
        souAnfitriao = false
        val digitado = codigoDigitado.trim().uppercase().filter { it.isLetterOrDigit() }
        Thread {
            try {
                if (digitado.length != 5) {
                    avisarFalha("O código da sala tem cinco letras ou números. Confira e tente de novo.")
                    return@Thread
                }
                val (status, corpo) = http("GET", "salas/$digitado/anfitriao")
                if (status != 200) throw IllegalStateException("O banco respondeu com o erro $status.")
                if (corpo.trim() == "null") {
                    avisarFalha("Não encontrei uma sala com esse código. Confira com o seu amigo.")
                    return@Thread
                }
                codigo = digitado
                ultimoSinalDoAnfitriao = System.currentTimeMillis()
                escutar(meuSid)
                enviarLinha(CAIXA_DO_ANFITRIAO, "$meuSid|OLA|$meuNome")
                vigiar()
                Thread.sleep(15000)
                if (!entrou && !encerrado) avisarFalha("A sala não respondeu. Confira o código e tente de novo.")
            } catch (e: Exception) {
                anotar("erro ao entrar na sala online: $e")
                if (!encerrado) avisarFalha("Não foi possível entrar na sala. Confira a internet e o código.")
            }
        }.start()
    }

    private fun tratarNoAmigo(linha: String) {
        ultimoSinalDoAnfitriao = System.currentTimeMillis()
        if (anfitriaoAusente) {
            anfitriaoAusente = false
            avisar("O anfitrião voltou.")
        }
        if (linha == FORA) {
            principal.post { ouvinte.aoPerderASala("Você ficou fora por tempo demais e saiu da sala.") }
            return
        }
        if (linha == Protocolo.CHEIA) {
            principal.post { ouvinte.aoFalharAoConectar("A sala já está cheia, ou o jogo já começou.") }
            return
        }
        val partes = Protocolo.partes(linha)
        when (partes[0]) {
            "SALA" -> {
                val nomes = Protocolo.nomesDaSala(partes.getOrElse(1) { "" })
                val primeira = !entrou
                entrou = true
                principal.post {
                    if (primeira) ouvinte.aoEntrarNaSala()
                    ouvinte.aoMudarJogadores(nomes)
                }
            }

            "MSG" -> {
                if (partes.size >= 3) {
                    val de = partes[1]
                    val texto = partes[2]
                    principal.post { ouvinte.aoReceberMensagem(de, texto) }
                }
            }

            "JOGADA", "INICIO" -> {
                val p = Protocolo.partes(linha, 4)
                if (p.size == 4) principal.post { ouvinte.aoReceberJogo(p[0], p[1], p[2], p[3]) }
            }
        }
    }

    // ---------- comum ----------

    override fun enviarMensagem(texto: String) {
        if (souAnfitriao) {
            val linha = Protocolo.mensagem(meuNome, texto)
            for (amigo in copiaDosAmigos()) enviarLinha(amigo.sid, linha)
        } else {
            enviarLinha(CAIXA_DO_ANFITRIAO, "$meuSid|MSG|${Protocolo.limpar(texto, 200)}")
        }
    }

    override fun enviarPara(nome: String, linha: String) {
        val amigo = copiaDosAmigos().firstOrNull { it.nome == nome } ?: return
        enviarLinha(amigo.sid, linha)
    }

    override fun enviarAcao(tipo: String, argumentos: String) {
        enviarLinha(CAIXA_DO_ANFITRIAO, "$meuSid|ACAO|$tipo|$argumentos")
    }

    override fun encerrar() {
        if (encerrado) return
        val eraAnfitriao = souAnfitriao
        val cod = codigo
        encerrado = true
        try {
            conexaoAberta?.disconnect()
        } catch (e: Exception) {
        }
        if (cod.isNotEmpty()) {
            // Em outra thread, porque a rede não pode ser usada na thread principal.
            Thread {
                try {
                    if (eraAnfitriao) {
                        http("DELETE", "salas/$cod")
                    } else {
                        http("POST", "salas/$cod/caixas/$CAIXA_DO_ANFITRIAO", JSONObject.quote("$meuSid|SAIR|"))
                        http("DELETE", "salas/$cod/caixas/$meuSid")
                    }
                } catch (e: Exception) {
                }
            }.start()
        }
        escritor.shutdown()
    }

    /** Manda uma linha para a caixa de entrada de alguém (em ordem, uma de cada vez). */
    private fun enviarLinha(caixa: String, linha: String) {
        if (codigo.isEmpty()) return
        try {
            escritor.execute {
                try {
                    val (status, _) = http("POST", "salas/$codigo/caixas/$caixa", JSONObject.quote(linha))
                    if (status != 200) anotar("envio recusado: erro $status")
                } catch (e: Exception) {
                    anotar("falha ao enviar: $e")
                }
            }
        } catch (e: Exception) {
            // a sala já foi encerrada
        }
    }

    /** Acompanha a caixa de entrada e entrega cada linha nova, apagando-a depois. */
    private fun escutar(caixa: String) {
        Thread {
            while (!encerrado) {
                try {
                    val conexao = URL("$urlBase/salas/$codigo/caixas/$caixa.json").openConnection() as HttpURLConnection
                    conexaoAberta = conexao
                    conexao.setRequestProperty("Accept", "text/event-stream")
                    conexao.connectTimeout = 10000
                    conexao.readTimeout = 75000
                    if (conexao.responseCode == 200) {
                        var evento = ""
                        conexao.inputStream.bufferedReader(Charsets.UTF_8).useLines { linhas ->
                            for (texto in linhas) {
                                if (encerrado) break
                                when {
                                    texto.startsWith("event:") -> evento = texto.removePrefix("event:").trim()
                                    texto.startsWith("data:") -> receber(caixa, evento, texto.removePrefix("data:").trim())
                                }
                            }
                        }
                    } else {
                        anotar("acompanhar a caixa deu erro ${conexao.responseCode}")
                    }
                    conexao.disconnect()
                } catch (e: Exception) {
                    if (!encerrado) anotar("conexão com a caixa caiu: $e")
                }
                if (!encerrado) {
                    try {
                        Thread.sleep(2000)
                    } catch (e: InterruptedException) {
                        return@Thread
                    }
                }
            }
        }.start()
    }

    private fun receber(caixa: String, evento: String, dados: String) {
        val novas = try {
            Sse.mensagens(evento, dados)
        } catch (e: Exception) {
            anotar("evento ilegível: $e")
            return
        }
        for ((id, linha) in novas) {
            val nova = synchronized(jaVistas) {
                val inedita = jaVistas.add(id)
                if (jaVistas.size > 500) jaVistas.remove(jaVistas.first())
                inedita
            }
            apagar(caixa, id)
            if (!nova) continue
            if (caixa == CAIXA_DO_ANFITRIAO) tratarNoAnfitriao(linha) else tratarNoAmigo(linha)
        }
    }

    private fun apagar(caixa: String, id: String) {
        try {
            escritor.execute {
                try {
                    http("DELETE", "salas/$codigo/caixas/$caixa/$id")
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
        }
    }

    /**
     * Chamado quando a pessoa sai do aplicativo ou volta para ele. Em segundo plano o Android pode
     * congelar a conexão, então esse tempo não conta como queda; ao voltar, reconecta na hora.
     */
    fun definirSegundoPlano(valor: Boolean) {
        emSegundoPlano = valor
        if (!valor && !encerrado) {
            val agora = System.currentTimeMillis()
            ultimoSinalDoAnfitriao = agora
            for (amigo in copiaDosAmigos()) amigo.visto = agora
            try {
                conexaoAberta?.disconnect() // a conexão antiga pode estar morta; a escuta abre outra
            } catch (e: Exception) {
            }
            if (!souAnfitriao && entrou) enviarLinha(CAIXA_DO_ANFITRIAO, "$meuSid|BATE|")
        }
    }

    /** Sinais de vida: cada lado avisa que está ali, e percebe quando o outro some. */
    private fun vigiar() {
        Thread {
            var volta = 0
            while (!encerrado) {
                try {
                    Thread.sleep(5000)
                } catch (e: InterruptedException) {
                    return@Thread
                }
                if (encerrado) return@Thread
                volta++
                if (emSegundoPlano) continue
                val agora = System.currentTimeMillis()
                if (souAnfitriao) {
                    for (amigo in copiaDosAmigos()) {
                        val silencio = agora - amigo.visto
                        // para quem sumiu, manda sinal só de vez em quando, para não encher a caixa dele
                        if (silencio < TEMPO_SEM_SINAL || volta % 6 == 0) enviarLinha(amigo.sid, "BATE")
                        if (silencio > TEMPO_DE_ESPERA) {
                            removerAmigo(amigo)
                        } else if (silencio > TEMPO_SEM_SINAL && !amigo.ausente) {
                            amigo.ausente = true
                            avisar("${amigo.nome} está ausente. Aguardando a volta.")
                        }
                    }
                } else if (entrou) {
                    enviarLinha(CAIXA_DO_ANFITRIAO, "$meuSid|BATE|")
                    val silencio = agora - ultimoSinalDoAnfitriao
                    if (silencio > TEMPO_DE_ESPERA) {
                        principal.post { ouvinte.aoPerderASala("A conexão com a sala foi perdida.") }
                        return@Thread
                    } else if (silencio > TEMPO_SEM_SINAL && !anfitriaoAusente) {
                        anfitriaoAusente = true
                        avisar("O anfitrião está ausente. Aguardando a volta.")
                    }
                }
            }
        }.start()
    }

    // ---------- rede ----------

    /** Faz um pedido ao banco e devolve o código HTTP e o texto da resposta. */
    private fun http(metodo: String, caminho: String, corpo: String? = null): Pair<Int, String> {
        val conexao = URL("$urlBase/${caminhoSeguro(caminho)}.json").openConnection() as HttpURLConnection
        try {
            conexao.requestMethod = metodo
            conexao.connectTimeout = 10000
            conexao.readTimeout = 15000
            if (corpo != null) {
                conexao.doOutput = true
                conexao.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conexao.outputStream.use { it.write(corpo.toByteArray(Charsets.UTF_8)) }
            }
            val status = conexao.responseCode
            val fluxo = if (status in 200..299) conexao.inputStream else conexao.errorStream
            val texto = fluxo?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Pair(status, texto)
        } finally {
            conexao.disconnect()
        }
    }

    private fun caminhoSeguro(caminho: String): String =
        caminho.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun anotar(texto: String) {
        principal.post { registro(texto) }
    }

    private fun avisar(texto: String) {
        principal.post { ouvinte.aoAvisar(texto) }
    }

    private fun avisarFalha(texto: String) {
        principal.post { ouvinte.aoFalharAoConectar(texto) }
    }

    companion object {
        private const val CAIXA_DO_ANFITRIAO = "anfitriao"
        private const val TEMPO_SEM_SINAL = 25000L

        /** Quanto tempo esperar alguém que sumiu antes de tirá-lo da sala (3 minutos). */
        private const val TEMPO_DE_ESPERA = 180000L
        private const val FORA = "FORA"

        /** Sem letras e números fáceis de confundir (0, O, 1, I). */
        private const val ALFABETO_DO_CODIGO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private const val ALFABETO_DAS_PESSOAS = "abcdefghijkmnpqrstuvwxyz23456789"

        private fun gerarTexto(tamanho: Int, alfabeto: String = ALFABETO_DAS_PESSOAS): String =
            (1..tamanho).map { alfabeto[Random.nextInt(alfabeto.length)] }.joinToString("")
    }
}
