package br.cacheta

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import br.cacheta.regras.VisaoDoJogo

/**
 * Sons do jogo (cartas, vez, fim). Os arquivos são gerados por tools/gerar_sons.py.
 * Tocam como som de jogo, junto com a voz, sem atrapalhar o TalkBack.
 */
class Sons(contexto: Context) {

    var ligados: Boolean = true

    private val atributos = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val piscina = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(atributos).build()
    private val ids = HashMap<String, Int>()

    init {
        for ((nome, recurso) in listOf(
            "descartar" to R.raw.descartar,
            "comprar" to R.raw.comprar,
            "pegar" to R.raw.pegar,
            "baixar" to R.raw.baixar,
            "embaralhar" to R.raw.embaralhar,
            "selecionar" to R.raw.selecionar,
            "vez" to R.raw.vez,
            "vitoria" to R.raw.vitoria,
            "fim" to R.raw.fim
        )) {
            ids[nome] = piscina.load(contexto, recurso, 1)
        }
    }

    fun tocar(nome: String, volume: Float = 1f) {
        if (!ligados) return
        val id = ids[nome] ?: return
        piscina.play(id, volume, volume, 1, 0, 1f)
    }

    /** Escolhe o som certo comparando a visão anterior com a nova (vale para jogadas de todos). */
    fun aoMudarAVisao(antes: VisaoDoJogo?, agora: VisaoDoJogo, aoAgendar: (Long, () -> Unit) -> Unit) {
        if (antes == null || antes.nomes != agora.nomes || antes.fimDeJogo) {
            tocar("embaralhar")
            return
        }
        val jogosAntes = antes.jogosNaMesa.sumOf { j -> j.sumOf { it.size } }
        val jogosAgora = agora.jogosNaMesa.sumOf { j -> j.sumOf { it.size } }
        val maosAntes = antes.quantidadeNaMao.sum()
        val maosAgora = agora.quantidadeNaMao.sum()
        when {
            jogosAgora > jogosAntes -> tocar("baixar")
            agora.cartasNoBolo < antes.cartasNoBolo -> tocar("comprar")
            maosAgora > maosAntes -> tocar("pegar")
            agora.descarte != antes.descarte -> tocar("descartar")
        }
        if (agora.fimDeJogo) {
            aoAgendar(450) { tocar(if (agora.vencedor == agora.meuIndice) "vitoria" else "fim") }
        } else if (agora.suaVez && !antes.suaVez) {
            aoAgendar(350) { tocar("vez") }
        }
    }

    fun encerrar() {
        piscina.release()
    }
}
