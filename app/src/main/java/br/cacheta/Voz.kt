package br.cacheta

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.accessibility.AccessibilityManager
import java.util.Locale

/**
 * A voz do próprio jogo (TextToSpeech), usada para narrar as jogadas.
 *
 * Só fala quando há leitor de tela ligado: quem enxerga lê na tela.
 * Cada fala avisa quando termina, para o jogo só mover o foco do TalkBack depois disso
 * (se o foco mudar antes, o TalkBack fala por cima e corta a frase).
 */
class Voz(
    private val contexto: Context,
    private val diag: Diagnostico,
    pacoteDoMotor: String? = null
) : TextToSpeech.OnInitListener {

    /** Motor de voz escolhido (pacote). Nulo = o padrão do sistema. */
    var pacoteDoMotor: String? = pacoteDoMotor
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var pronta = false
    private var falhou = false
    private var contador = 0
    private val aoTerminar = HashMap<String, () -> Unit>()
    private val pendentes = ArrayList<Pair<String, () -> Unit>>()

    init {
        tts = criarMotor(pacoteDoMotor)
    }

    private fun criarMotor(pacote: String?): TextToSpeech =
        if (pacote == null) TextToSpeech(contexto, this) else TextToSpeech(contexto, this, pacote)

    /** Motores de voz instalados no aparelho (Google, Eloquence, etc.). */
    fun motores(): List<TextToSpeech.EngineInfo> = tts?.engines ?: emptyList()

    fun rotuloDoMotor(pacote: String?): String =
        if (pacote == null) "padrão do sistema"
        else motores().firstOrNull { it.name == pacote }?.label ?: pacote

    /** Passa a narrar com outro motor de voz. As falas que já estavam na fila continuam esperando. */
    fun trocarMotor(pacote: String?) {
        pacoteDoMotor = pacote
        pronta = false
        falhou = false
        tts?.stop()
        tts?.shutdown()
        tts = criarMotor(pacote)
    }

    override fun onInit(status: Int) {
        val motor = tts
        if (status != TextToSpeech.SUCCESS && pacoteDoMotor != null) {
            // O motor escolhido não abriu: volta para o padrão do sistema, para não ficar sem voz.
            diag.registrar("motor de voz $pacoteDoMotor falhou; voltando ao padrão")
            pacoteDoMotor = null
            tts?.shutdown()
            tts = criarMotor(null)
            return
        }
        if (status != TextToSpeech.SUCCESS || motor == null) {
            falhou = true
            liberarPendentes()
            return
        }
        motor.setLanguage(Locale("pt", "BR"))
        motor.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                terminou(utteranceId)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                terminou(utteranceId)
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                terminou(utteranceId)
            }
        })
        pronta = true
        val fila = ArrayList(pendentes)
        pendentes.clear()
        for ((texto, depois) in fila) dizer(texto, depois)
    }

    /** Verdadeiro se o TalkBack (ou outro leitor de tela com exploração por toque) está ligado. */
    fun leitorDeTelaLigado(): Boolean {
        val gerente = contexto.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        return gerente.isEnabled && gerente.isTouchExplorationEnabled
    }

    /**
     * Narra o texto e, quando a fala terminar, chama [depois].
     * Sem leitor de tela, não fala nada e chama [depois] logo em seguida.
     * As falas entram em fila: nenhuma interrompe a anterior.
     */
    fun falar(texto: String, depois: () -> Unit = {}) {
        if (!leitorDeTelaLigado()) {
            handler.post { depois() }
            return
        }
        diag.registrar("fala: $texto")
        if (!pronta) {
            if (falhou) {
                handler.post { depois() }
            } else {
                pendentes.add(Pair(texto, depois))
            }
            return
        }
        dizer(texto, depois)
    }

    /** Fala logo, cortando o que estiver sendo dito: para avisos rápidos, como a coluna de uma peça. */
    fun falarJa(texto: String) {
        if (!leitorDeTelaLigado() || !pronta) return
        diag.registrar("fala já: $texto")
        tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "ja${contador++}")
    }

    fun encerrar() {
        handler.removeCallbacksAndMessages(null)
        aoTerminar.clear()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun dizer(texto: String, depois: () -> Unit) {
        val id = "fala${contador++}"
        aoTerminar[id] = depois
        // Segurança: se o motor de voz nunca avisar que terminou, o jogo não fica preso.
        handler.postDelayed({ aoTerminar.remove(id)?.invoke() }, 30000)
        val resultado = tts?.speak(texto, TextToSpeech.QUEUE_ADD, null, id)
        if (resultado != TextToSpeech.SUCCESS) {
            handler.post { aoTerminar.remove(id)?.invoke() }
        }
    }

    private fun terminou(id: String?) {
        if (id == null) return
        handler.post { aoTerminar.remove(id)?.invoke() }
    }

    private fun liberarPendentes() {
        val fila = ArrayList(pendentes)
        pendentes.clear()
        for ((_, depois) in fila) handler.post { depois() }
    }
}
