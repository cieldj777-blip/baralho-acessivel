package br.cacheta

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Procura na aba Releases do GitHub se existe uma versão mais nova do aplicativo.
 * O nome da Release é "v0.1-N", onde N é o mesmo número da versão instalada (versionCode).
 */
object Atualizador {

    private const val ENDERECO = "https://api.github.com/repos/cieldj777-blip/baralho-acessivel/releases/latest"

    sealed class Resultado {
        class Nova(val numero: Int, val link: String) : Resultado()
        object EmDia : Resultado()
        class Falha(val motivo: String) : Resultado()
    }

    /** Consulta o GitHub em segundo plano e responde na thread principal. */
    fun verificar(versaoInstalada: Int, aoTerminar: (Resultado) -> Unit) {
        val principal = Handler(Looper.getMainLooper())
        Thread {
            val resultado = try {
                consultar(versaoInstalada)
            } catch (e: Exception) {
                Resultado.Falha("Não foi possível consultar as atualizações. Confira a internet.")
            }
            principal.post { aoTerminar(resultado) }
        }.start()
    }

    private fun consultar(versaoInstalada: Int): Resultado {
        val conexao = URL(ENDERECO).openConnection() as HttpURLConnection
        conexao.connectTimeout = 10000
        conexao.readTimeout = 10000
        conexao.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (conexao.responseCode == 404) {
                return Resultado.Falha(
                    "Não encontrei a página das versões. Talvez o repositório ainda esteja privado."
                )
            }
            if (conexao.responseCode != 200) {
                return Resultado.Falha("O GitHub respondeu com o erro ${conexao.responseCode}.")
            }
            val texto = conexao.inputStream.bufferedReader().use { it.readText() }
            return interpretar(texto, versaoInstalada)
        } finally {
            conexao.disconnect()
        }
    }

    /** Separado para poder ser testado sem internet. */
    internal fun interpretar(json: String, versaoInstalada: Int): Resultado {
        val release = JSONObject(json)
        val numero = release.getString("tag_name").substringAfterLast('-').toIntOrNull()
            ?: return Resultado.Falha("Não entendi o número da última versão.")
        if (numero <= versaoInstalada) return Resultado.EmDia
        val arquivos = release.getJSONArray("assets")
        for (i in 0 until arquivos.length()) {
            val arquivo = arquivos.getJSONObject(i)
            if (arquivo.getString("name").endsWith(".apk")) {
                return Resultado.Nova(numero, arquivo.getString("browser_download_url"))
            }
        }
        return Resultado.Falha("A versão nova não tem o arquivo do aplicativo.")
    }
}
