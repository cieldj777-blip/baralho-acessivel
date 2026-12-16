package br.cacheta.rede

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * Convites para jogar: quem cria uma sala online pode chamar um amigo pelo código de amigo dele.
 * O convite vai para a caixa de entrada do amigo no mesmo banco do jogo online
 * (salas/CÓDIGO-DO-AMIGO/caixas/convite); quando o amigo está com o jogo aberto, recebe na hora.
 */
class Convites(
    private val urlBase: String,
    private val meuCodigo: String,
    private val aoReceber: (nome: String, codigoDoAmigo: String, sala: String) -> Unit,
    private val registro: (String) -> Unit = {}
) {
    private val principal = Handler(Looper.getMainLooper())
    private val apagador = Executors.newSingleThreadExecutor()
    private val jaVistos = LinkedHashSet<String>()

    @Volatile
    private var ativo = false

    @Volatile
    private var conexaoAberta: HttpURLConnection? = null

    /** Começa a ouvir a caixa de convites. Pode ser chamado de novo sem efeito. */
    fun iniciar() {
        if (ativo) return
        ativo = true
        Thread {
            while (ativo) {
                try {
                    val conexao = URL("$urlBase/salas/$meuCodigo/caixas/convite.json").openConnection() as HttpURLConnection
                    conexaoAberta = conexao
                    conexao.setRequestProperty("Accept", "text/event-stream")
                    conexao.connectTimeout = 10000
                    conexao.readTimeout = 75000
                    if (conexao.responseCode == 200) {
                        var evento = ""
                        conexao.inputStream.bufferedReader(Charsets.UTF_8).useLines { linhas ->
                            for (texto in linhas) {
                                if (!ativo) break
                                when {
                                    texto.startsWith("event:") -> evento = texto.removePrefix("event:").trim()
                                    texto.startsWith("data:") -> receber(evento, texto.removePrefix("data:").trim())
                                }
                            }
                        }
                    }
                    conexao.disconnect()
                } catch (e: Exception) {
                    if (ativo) principal.post { registro("convites: conexão caiu: $e") }
                }
                if (ativo) {
                    try {
                        Thread.sleep(3000)
                    } catch (e: InterruptedException) {
                        return@Thread
                    }
                }
            }
        }.start()
    }

    fun parar() {
        ativo = false
        try {
            conexaoAberta?.disconnect()
        } catch (e: Exception) {
        }
    }

    private fun receber(evento: String, dados: String) {
        val novos = try {
            Sse.mensagens(evento, dados)
        } catch (e: Exception) {
            return
        }
        for ((id, linha) in novos) {
            val inedito = synchronized(jaVistos) {
                val novo = jaVistos.add(id)
                if (jaVistos.size > 100) jaVistos.remove(jaVistos.first())
                novo
            }
            apagarConvite(id)
            if (!inedito) continue
            val convite = interpretar(linha) ?: continue
            // Convite velho: se a sala já acabou, não adianta chamar.
            val (status, corpo) = consultarBanco("GET", "salas/${convite.sala}/anfitriao")
            if (status == 200 && corpo.trim() != "null") {
                principal.post { aoReceber(convite.nome, convite.codigoDoAmigo, convite.sala) }
            }
        }
    }

    private fun apagarConvite(id: String) {
        try {
            apagador.execute {
                try {
                    consultarBanco("DELETE", "salas/$meuCodigo/caixas/convite/$id")
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
        }
    }

    class Convite(val nome: String, val codigoDoAmigo: String, val sala: String)

    companion object {
        /** Lê "CONVITE|nome|código de quem chama|sala". */
        fun interpretar(linha: String): Convite? {
            val p = linha.split("|", limit = 4)
            if (p.size != 4 || p[0] != "CONVITE") return null
            val nome = Protocolo.limparNome(p[1])
            val codigo = Amigos.normalizar(p[2])
            val sala = p[3].trim().uppercase().filter { it.isLetterOrDigit() }
            if (nome.isEmpty() || codigo.length != Amigos.TAMANHO_DO_CODIGO || sala.length != 5) return null
            return Convite(nome, codigo, sala)
        }

        fun montar(meuNome: String, meuCodigo: String, sala: String): String =
            "CONVITE|${Protocolo.limparNome(meuNome).ifEmpty { "Amigo" }}|$meuCodigo|$sala"

        /** Manda o convite em segundo plano; [depois] diz se deu certo (na thread principal). */
        fun enviar(
            urlBase: String,
            codigoDoAmigo: String,
            meuNome: String,
            meuCodigo: String,
            sala: String,
            depois: (Boolean) -> Unit
        ) {
            val principal = Handler(Looper.getMainLooper())
            Thread {
                val ok = try {
                    val (status, _) = http(
                        "POST", "salas/$codigoDoAmigo/caixas/convite", JSONObject.quote(montar(meuNome, meuCodigo, sala)), urlBase
                    )
                    status == 200
                } catch (e: Exception) {
                    false
                }
                principal.post { depois(ok) }
            }.start()
        }

        private fun http(metodo: String, caminho: String, corpo: String? = null, base: String = Online.URL_DO_BANCO): Pair<Int, String> {
            val seguro = caminho.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
            val conexao = URL("$base/$seguro.json").openConnection() as HttpURLConnection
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
                return Pair(status, fluxo?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
            } finally {
                conexao.disconnect()
            }
        }
    }

    private fun consultarBanco(metodo: String, caminho: String): Pair<Int, String> = http(metodo, caminho, null, urlBase)
}
