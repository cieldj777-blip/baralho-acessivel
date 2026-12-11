package br.cacheta.rede

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.os.Handler
import android.os.Looper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Sala de jogo por Bluetooth.
 *
 * Quem cria a sala é o anfitrião e aceita até 3 amigos (jogo para até 4 pessoas).
 * Os amigos só conversam com o anfitrião, que repassa o que for preciso aos outros.
 *
 * Todos os avisos para o [Ouvinte] chegam na thread principal.
 */
class SalaBluetooth(
    private val adaptador: BluetoothAdapter,
    meuNome: String,
    private val ouvinte: Ouvinte,
    private val registro: (String) -> Unit = {}
) : SalaDeJogo {

    interface Ouvinte {
        /** A lista de jogadores da sala mudou. O primeiro nome é o do anfitrião. */
        fun aoMudarJogadores(nomes: List<String>)

        /** Amigo: a conexão com o anfitrião deu certo e a sala respondeu. */
        fun aoEntrarNaSala()

        fun aoReceberMensagem(de: String, texto: String)

        /** Anfitrião: um amigo pediu uma jogada. */
        fun aoReceberAcao(de: String, tipo: String, argumentos: String)

        /** Amigo: o anfitrião mandou uma jogada ou o início da partida (comando "JOGADA" ou "INICIO"). */
        fun aoReceberJogo(comando: String, fala: String, foco: String, visao: String)

        /** Avisos soltos: alguém entrou, alguém saiu. */
        fun aoAvisar(texto: String)

        /** Amigo: não foi possível conectar. */
        fun aoFalharAoConectar(texto: String)

        /** Amigo: a conexão com a sala caiu depois de conectar. */
        fun aoPerderASala(texto: String)

        /** Anfitrião online: a sala foi criada e este é o código para os amigos entrarem. */
        fun aoCriarSalaOnline(codigo: String) {}
    }

    private class Amigo(val socket: BluetoothSocket, val saida: OutputStream) {
        @Volatile
        var nome: String = ""
    }

    private val principal = Handler(Looper.getMainLooper())
    private val escritor = Executors.newSingleThreadExecutor()
    private val meuNome: String = Protocolo.limparNome(meuNome).ifEmpty { "Jogador" }

    /** Durante a partida ninguém novo entra na sala. */
    @Volatile
    private var entradaFechada = false

    override fun fecharEntrada() {
        entradaFechada = true
    }

    override fun abrirEntrada() {
        entradaFechada = false
    }

    /** Nomes na sala, o do anfitrião primeiro; é a ordem dos jogadores na partida. */
    override fun jogadores(): List<String> = nomesDosJogadores()

    private val amigos = ArrayList<Amigo>() // só no anfitrião
    private var servidor: BluetoothServerSocket? = null
    private var socketDoAnfitriao: BluetoothSocket? = null // só no amigo
    private var saidaDoAnfitriao: OutputStream? = null

    @Volatile
    private var encerrado = false

    @Volatile
    private var entrou = false

    override var souAnfitriao = false
        private set

    // ---------- anfitrião ----------

    fun criar(): Boolean {
        souAnfitriao = true
        try {
            // A versão "insegura" não exige parear os aparelhos antes; aqui não há dado sensível.
            servidor = adaptador.listenUsingInsecureRfcommWithServiceRecord("Cacheta Acessivel", UUID_DO_JOGO)
        } catch (e: Exception) {
            anotar("erro ao abrir a sala: $e")
            avisarFalha("Não foi possível abrir a sala: ${e.message ?: "erro desconhecido"}.")
            return false
        }
        anotar("sala aberta, aguardando amigos")
        Thread { aceitarAmigos() }.start()
        avisarJogadores()
        return true
    }

    private fun aceitarAmigos() {
        val ouvindo = servidor ?: return
        while (!encerrado) {
            val socket = try {
                ouvindo.accept()
            } catch (e: Exception) {
                if (!encerrado) anotar("accept falhou: $e")
                break
            }
            anotar("um aparelho se conectou à sala")
            Thread { atenderAmigo(socket) }.start()
        }
    }

    private fun atenderAmigo(socket: BluetoothSocket) {
        val amigo = try {
            Amigo(socket, socket.outputStream)
        } catch (e: Exception) {
            fechar(socket)
            return
        }
        try {
            val leitor = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
            var linha = leitor.readLine()
            while (linha != null && !encerrado) {
                tratarNoAnfitriao(amigo, linha)
                linha = leitor.readLine()
            }
        } catch (e: Exception) {
            if (!encerrado) anotar("leitura do amigo ${amigo.nome} terminou: $e")
        }
        val estavaNaSala = synchronized(amigos) { amigos.remove(amigo) }
        fechar(socket)
        if (estavaNaSala && !encerrado) {
            avisar("${amigo.nome} saiu da sala.")
            transmitirJogadores()
        }
    }

    private fun tratarNoAnfitriao(amigo: Amigo, linha: String) {
        val partes = Protocolo.partes(linha)
        when (partes[0]) {
            "OLA" -> {
                if (amigo.nome.isNotEmpty()) return
                val entrada = synchronized(amigos) {
                    if (entradaFechada || amigos.size >= Protocolo.MAXIMO_DE_AMIGOS) {
                        false
                    } else {
                        val usados = listOf(meuNome) + amigos.map { it.nome }
                        amigo.nome = Protocolo.nomeUnico(partes.getOrElse(1) { "" }, usados)
                        amigos.add(amigo)
                        true
                    }
                }
                if (!entrada) {
                    enviar(amigo.saida, Protocolo.CHEIA)
                    return
                }
                avisar("${amigo.nome} entrou na sala.")
                transmitirJogadores()
            }

            "MSG" -> {
                if (amigo.nome.isEmpty() || partes.size < 3) return
                val texto = partes[2]
                principal.post { ouvinte.aoReceberMensagem(amigo.nome, texto) }
                val repasse = Protocolo.mensagem(amigo.nome, texto)
                for (outro in copiaDosAmigos()) {
                    if (outro !== amigo && outro.nome.isNotEmpty()) enviar(outro.saida, repasse)
                }
            }

            "ACAO" -> {
                if (amigo.nome.isEmpty() || partes.size < 3) return
                val tipo = partes[1]
                val argumentos = partes[2]
                principal.post { ouvinte.aoReceberAcao(amigo.nome, tipo, argumentos) }
            }
        }
    }

    /** Anfitrião: manda uma linha só para o amigo com esse nome. */
    override fun enviarPara(nome: String, linha: String) {
        val amigo = copiaDosAmigos().firstOrNull { it.nome == nome } ?: return
        enviar(amigo.saida, linha)
    }

    /** Amigo: pede uma jogada ao anfitrião. */
    override fun enviarAcao(tipo: String, argumentos: String) {
        enviar(saidaDoAnfitriao, Protocolo.acao(tipo, argumentos))
    }

    private fun copiaDosAmigos(): List<Amigo> = synchronized(amigos) { ArrayList(amigos) }

    private fun nomesDosJogadores(): List<String> =
        listOf(meuNome) + copiaDosAmigos().map { it.nome }.filter { it.isNotEmpty() }

    private fun transmitirJogadores() {
        val nomes = nomesDosJogadores()
        val linha = Protocolo.sala(nomes)
        for (amigo in copiaDosAmigos()) {
            if (amigo.nome.isNotEmpty()) enviar(amigo.saida, linha)
        }
        principal.post { ouvinte.aoMudarJogadores(nomes) }
    }

    private fun avisarJogadores() {
        val nomes = nomesDosJogadores()
        principal.post { ouvinte.aoMudarJogadores(nomes) }
    }

    // ---------- amigo ----------

    fun entrar(dispositivo: BluetoothDevice) {
        souAnfitriao = false
        Thread { conectar(dispositivo) }.start()
    }

    private fun conectar(dispositivo: BluetoothDevice) {
        val socket = try {
            adaptador.cancelDiscovery()
            val novo = dispositivo.createInsecureRfcommSocketToServiceRecord(UUID_DO_JOGO)
            novo.connect()
            novo
        } catch (e: Exception) {
            if (!encerrado) {
                anotar("falha ao conectar: $e")
                avisarFalha(
                    "Não foi possível conectar. Confira se o seu amigo já criou a partida " +
                        "e escolheu esse aparelho."
                )
            }
            return
        }
        socketDoAnfitriao = socket
        anotar("conectado ao anfitrião")
        try {
            saidaDoAnfitriao = socket.outputStream
            enviar(saidaDoAnfitriao, Protocolo.ola(meuNome))
            val leitor = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
            var linha = leitor.readLine()
            while (linha != null && !encerrado) {
                tratarNoAmigo(linha)
                linha = leitor.readLine()
            }
        } catch (e: Exception) {
            if (!encerrado) anotar("leitura da sala terminou: $e")
        }
        fechar(socket)
        if (!encerrado) {
            val texto = if (entrou) "A conexão com a sala foi perdida." else "A sala não aceitou a conexão."
            principal.post { if (entrou) ouvinte.aoPerderASala(texto) else ouvinte.aoFalharAoConectar(texto) }
        }
    }

    private fun tratarNoAmigo(linha: String) {
        if (linha == Protocolo.CHEIA) {
            principal.post { ouvinte.aoFalharAoConectar("A sala já está cheia.") }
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
                if (p.size == 4) {
                    principal.post { ouvinte.aoReceberJogo(p[0], p[1], p[2], p[3]) }
                }
            }
        }
    }

    // ---------- comum ----------

    /** Mensagem de teste para os outros da sala. */
    override fun enviarMensagem(texto: String) {
        if (souAnfitriao) {
            val linha = Protocolo.mensagem(meuNome, texto)
            for (amigo in copiaDosAmigos()) {
                if (amigo.nome.isNotEmpty()) enviar(amigo.saida, linha)
            }
        } else {
            enviar(saidaDoAnfitriao, Protocolo.mensagem(meuNome, texto))
        }
    }

    override fun encerrar() {
        encerrado = true
        try {
            servidor?.close()
        } catch (e: Exception) {
        }
        servidor = null
        for (amigo in copiaDosAmigos()) fechar(amigo.socket)
        synchronized(amigos) { amigos.clear() }
        fechar(socketDoAnfitriao)
        socketDoAnfitriao = null
        escritor.shutdown()
    }

    private fun enviar(saida: OutputStream?, linha: String) {
        if (saida == null) return
        try {
            escritor.execute {
                try {
                    synchronized(saida) {
                        saida.write((linha + "\n").toByteArray(Charsets.UTF_8))
                        saida.flush()
                    }
                } catch (e: Exception) {
                    // quem recebe vai perceber a queda pela leitura
                }
            }
        } catch (e: Exception) {
            // a sala já foi encerrada
        }
    }

    private fun fechar(socket: BluetoothSocket?) {
        try {
            socket?.close()
        } catch (e: Exception) {
        }
    }

    /** Registra um detalhe técnico no relatório de diagnóstico (sempre na thread principal). */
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
        /** Identificador do serviço do jogo: os dois celulares precisam usar o mesmo. */
        val UUID_DO_JOGO: UUID = UUID.fromString("7c9b3a52-5d1e-4f6a-9b2c-3a8e1d4f0c77")
    }
}
