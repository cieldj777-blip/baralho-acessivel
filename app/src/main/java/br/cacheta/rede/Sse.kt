package br.cacheta.rede

import org.json.JSONObject

/**
 * Lê os eventos que o Firebase (Realtime Database) manda quando se acompanha um local do banco.
 * Cada mensagem do jogo é um texto guardado com um nome gerado pelo banco, em ordem de chegada.
 */
object Sse {

    /** Devolve pares (nome da mensagem, texto) de um evento "put" ou "patch", na ordem certa. */
    fun mensagens(evento: String, dados: String): List<Pair<String, String>> {
        if (evento != "put" && evento != "patch") return emptyList()
        val obj = JSONObject(dados)
        if (obj.isNull("data")) return emptyList()
        val caminho = obj.optString("path", "/")
        val dado = obj.get("data")
        if (caminho == "/") {
            if (dado !is JSONObject) return emptyList()
            val resultado = ArrayList<Pair<String, String>>()
            for (chave in dado.keys().asSequence().sorted()) {
                val texto = dado.opt(chave)
                if (texto is String) resultado.add(Pair(chave, texto))
            }
            return resultado
        }
        val nome = caminho.trimStart('/')
        return if (!nome.contains('/') && dado is String) listOf(Pair(nome, dado)) else emptyList()
    }
}
