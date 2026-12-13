package br.cacheta

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro de diagnóstico do foco do TalkBack (desligado por padrão).
 *
 * Anota, com horário, para onde o foco foi, os toques, as falas do jogo e as ações.
 * A pessoa joga, compartilha o relatório e dá para ver onde o foco se perdeu.
 */
class Diagnostico {

    var ativo = false

    private val linhas = ArrayDeque<String>()
    private val formato = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    val temRegistros: Boolean
        get() = linhas.isNotEmpty()

    fun registrar(texto: String) {
        if (!ativo) return
        linhas.addLast("${formato.format(Date())} $texto")
        while (linhas.size > 800) linhas.removeFirst()
    }

    fun limpar() {
        linhas.clear()
    }

    fun relatorio(contexto: Context): String {
        val metricas = contexto.resources.displayMetrics
        val texto = StringBuilder()
        texto.appendLine("Relatório do foco do TalkBack - Blind Game Collection")
        texto.appendLine("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL}")
        texto.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        texto.appendLine("TalkBack: ${versaoDoTalkBack(contexto)}")
        texto.appendLine("Tamanho da fonte: ${contexto.resources.configuration.fontScale}")
        texto.appendLine("Tela: ${metricas.widthPixels} x ${metricas.heightPixels} px, densidade ${metricas.density}")
        texto.appendLine()
        for (linha in linhas) texto.appendLine(linha)
        return texto.toString()
    }

    private fun versaoDoTalkBack(contexto: Context): String =
        try {
            @Suppress("DEPRECATION")
            contexto.packageManager.getPackageInfo("com.google.android.marvin.talkback", 0).versionName ?: "desconhecida"
        } catch (e: Exception) {
            "não encontrado"
        }
}
