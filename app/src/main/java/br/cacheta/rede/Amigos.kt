package br.cacheta.rede

import kotlin.random.Random

/**
 * Lista de amigos guardada no aparelho. Cada pessoa tem um código de amigo próprio (sete letras
 * e números), que passa para quem quiser chamá-la; quem recebe o código guarda com um nome.
 *
 * Não depende do Android: [ler] e [gravar] só entregam e guardam o texto da lista.
 */
class Amigos(private val ler: () -> String, private val gravar: (String) -> Unit) {

    class Amigo(val codigo: String, val nome: String)

    fun lista(): List<Amigo> =
        ler().lines().mapNotNull { linha ->
            val p = linha.split(";", limit = 2)
            if (p.size == 2 && p[0].isNotEmpty() && p[1].isNotEmpty()) Amigo(p[0], p[1]) else null
        }

    /** Devolve um texto de erro, ou null se deu certo. Se o código já existe, troca o nome. */
    fun adicionar(codigoDigitado: String, nomeDigitado: String, meuCodigo: String): String? {
        val codigo = normalizar(codigoDigitado)
        if (codigo.length != TAMANHO_DO_CODIGO) {
            return "O código de amigo tem $TAMANHO_DO_CODIGO letras ou números. Confira e tente de novo."
        }
        if (codigo == meuCodigo) return "Esse é o seu próprio código."
        val nome = Protocolo.limparNome(nomeDigitado)
        if (nome.isEmpty()) return "Digite o nome do amigo."
        val outros = lista().filter { it.codigo != codigo }
        guardar(outros + Amigo(codigo, nome))
        return null
    }

    fun remover(codigo: String) {
        guardar(lista().filter { it.codigo != codigo })
    }

    private fun guardar(amigos: List<Amigo>) {
        gravar(amigos.joinToString("\n") { "${it.codigo};${it.nome}" })
    }

    companion object {
        const val TAMANHO_DO_CODIGO = 7

        /** Sem letras e números fáceis de confundir (0, O, 1, I). */
        private const val ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        fun normalizar(texto: String): String = texto.trim().uppercase().filter { it.isLetterOrDigit() }

        fun gerarCodigo(): String = (1..TAMANHO_DO_CODIGO).map { ALFABETO[Random.nextInt(ALFABETO.length)] }.joinToString("")
    }
}
