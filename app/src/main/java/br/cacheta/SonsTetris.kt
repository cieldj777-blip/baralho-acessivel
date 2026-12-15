package br.cacheta

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Sons do Tetris. A coluna da peça vira posição no estéreo (esquerda a direita)
 * e a altura onde ela cairia vira o tom (grave é baixo, agudo é alto).
 */
class SonsTetris(contexto: Context) {

    var ligados = true

    private val piscina = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    /** Um pacote de sons por posição da lista [PACOTES]. */
    private val ids = ArrayList<HashMap<String, Int>>()

    /** Qual pacote de sons está valendo. */
    var pacote = 0

    init {
        val pacotes = listOf(
            listOf(
                "clique" to R.raw.tetris_clique,
                "guia" to R.raw.tetris_guia,
                "girar" to R.raw.tetris_girar,
                "descer" to R.raw.tetris_descer,
                "bloqueado" to R.raw.tetris_bloqueado,
                "travar" to R.raw.tetris_travar,
                "linha" to R.raw.tetris_linha,
                "linha2" to R.raw.tetris_linha2,
                "linha3" to R.raw.tetris_linha3,
                "quatro" to R.raw.tetris_quatro,
                "nivel" to R.raw.tetris_nivel,
                "fim" to R.raw.tetris_fim,
                "nova" to R.raw.tetris_nova,
                "nascer" to R.raw.tetris_nascer,
                "bomba" to R.raw.tetris_bomba
            ),
            listOf(
                "clique" to R.raw.tetris_buzzer_clique,
                "guia" to R.raw.tetris_buzzer_guia,
                "girar" to R.raw.tetris_buzzer_girar,
                "descer" to R.raw.tetris_buzzer_descer,
                "bloqueado" to R.raw.tetris_buzzer_bloqueado,
                "travar" to R.raw.tetris_buzzer_travar,
                "linha" to R.raw.tetris_buzzer_linha,
                "linha2" to R.raw.tetris_buzzer_linha2,
                "linha3" to R.raw.tetris_buzzer_linha3,
                "quatro" to R.raw.tetris_buzzer_quatro,
                "nivel" to R.raw.tetris_buzzer_nivel,
                "fim" to R.raw.tetris_buzzer_fim,
                "nova" to R.raw.tetris_buzzer_nova,
                "nascer" to R.raw.tetris_buzzer_nascer,
                "bomba" to R.raw.tetris_buzzer_bomba
            ),
            listOf(
                "clique" to R.raw.tetris_cristal_clique,
                "guia" to R.raw.tetris_cristal_guia,
                "girar" to R.raw.tetris_cristal_girar,
                "descer" to R.raw.tetris_cristal_descer,
                "bloqueado" to R.raw.tetris_cristal_bloqueado,
                "travar" to R.raw.tetris_cristal_travar,
                "linha" to R.raw.tetris_cristal_linha,
                "linha2" to R.raw.tetris_cristal_linha2,
                "linha3" to R.raw.tetris_cristal_linha3,
                "quatro" to R.raw.tetris_cristal_quatro,
                "nivel" to R.raw.tetris_cristal_nivel,
                "fim" to R.raw.tetris_cristal_fim,
                "nova" to R.raw.tetris_cristal_nova,
                "nascer" to R.raw.tetris_cristal_nascer,
                "bomba" to R.raw.tetris_cristal_bomba
            )
        )
        for (lista in pacotes) {
            val mapa = HashMap<String, Int>()
            for ((nome, recurso) in lista) mapa[nome] = piscina.load(contexto, recurso, 1)
            ids.add(mapa)
        }
    }

    private fun idDe(nome: String): Int? = ids[pacote.coerceIn(0, ids.size - 1)][nome]

    fun tocar(nome: String, volume: Float = 1f, velocidade: Float = 1f) {
        if (!ligados) return
        val id = idDe(nome) ?: return
        piscina.play(id, volume, volume, 1, 0, velocidade.coerceIn(0.5f, 2f))
    }

    /** Toca [nome] vindo do lado da [coluna] (0 a 9), com o tom pedido. */
    fun naColuna(nome: String, coluna: Int, velocidade: Float = 1f, volume: Float = 1f) {
        if (!ligados) return
        val id = idDe(nome) ?: return
        val ang = coluna.coerceIn(0, 9) / 9.0 * (PI / 2)
        val esquerda = (0.15 + 0.85 * cos(ang)).toFloat() * volume
        val direita = (0.15 + 0.85 * sin(ang)).toFloat() * volume
        piscina.play(id, esquerda, direita, 1, 0, velocidade.coerceIn(0.5f, 2f))
    }

    /** Tom da altura: pouso baixo é grave, pouso alto é agudo. */
    fun tomDaAltura(altura: Int): Float = (0.55f + altura * 0.075f).coerceIn(0.55f, 2f)

    companion object {
        val PACOTES = listOf("Padrão", "Buzzer", "Cristal")
    }

    fun encerrar() {
        piscina.release()
    }
}
