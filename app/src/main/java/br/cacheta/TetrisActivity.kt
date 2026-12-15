package br.cacheta

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import br.cacheta.regras.Lance
import br.cacheta.regras.Tetris
import br.cacheta.regras.ModoDeJogo
import br.cacheta.regras.TipoDePeca
import kotlin.math.max
import kotlin.math.min

/**
 * Tetris para jogar de olhos fechados: a posição da peça vira som (esquerda e direita no estéreo,
 * tom pela altura onde ela cairia) e os botões ficam sempre nos mesmos lugares da tela.
 *
 * Quem enxerga vê o tabuleiro e joga com os mesmos botões.
 */
class TetrisActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val diag = Diagnostico()
    private lateinit var voz: Voz
    private lateinit var sons: SonsTetris

    private var jogo = Tetris()
    private lateinit var tvStatus: TextView
    private lateinit var tabuleiro: TabuleiroView
    private lateinit var btnPausar: Button
    private var pausadoPeloJogador = false
    private lateinit var raiz: LinearLayout
    private lateinit var carcaca: CarcacaDrawable
    private lateinit var fileiraDaDivisao: View
    private val botoesRedondos = ArrayList<Pair<Button, Int>>()
    private val rotulosDecorativos = ArrayList<TextView>()
    private var indiceDaCor: Int
        get() = prefs.getInt("tetris_cor", 0).coerceIn(0, TEMAS.size - 1)
        set(valor) = prefs.edit().putInt("tetris_cor", valor).apply()
    private var escolhendo = false
    private var indiceDosSons: Int
        get() = prefs.getInt("tetris_pacote_de_sons", 0).coerceIn(0, SonsTetris.PACOTES.size - 1)
        set(valor) = prefs.edit().putInt("tetris_pacote_de_sons", valor).apply()
    private val modos = ModoDeJogo.values()
    private var indiceDoModo: Int
        get() = prefs.getInt("tetris_modo", 0).coerceIn(0, modos.size - 1)
        set(valor) = prefs.edit().putInt("tetris_modo", valor).apply()

    private var pausado = false
    private val prefs get() = getSharedPreferences("cacheta", MODE_PRIVATE)
    private var velocidade: Int
        get() = prefs.getInt("tetris_velocidade", 0)
        set(valor) = prefs.edit().putInt("tetris_velocidade", valor).apply()

    private val passo = object : Runnable {
        override fun run() {
            if (escolhendo || pausado || pausadoPeloJogador || jogo.fimDeJogo || velocidade == 0) return
            val lance = jogo.descer()
            depoisDeJogar(lance, TipoDeJogada.QUEDA)
            if (lance.moveu && !lance.travou && !jogo.fimDeJogo) voz.falarJa("${jogo.linhaDePouso() - jogo.linha}")
            if (!jogo.fimDeJogo) handler.postDelayed(this, intervalo())
        }
    }

    private enum class TipoDeJogada { LADO, GIRO, QUEDA, SOLTAR }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voz = Voz(this, diag, prefs.getString("motor", null))
        sons = SonsTetris(this)
        sons.ligados = prefs.getBoolean("sons", true)
        sons.pacote = indiceDosSons
        setContentView(montarTela())
        escolherModo()
    }

    override fun onPause() {
        pausado = true
        handler.removeCallbacks(passo)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        pausado = false
        agendarQueda()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        voz.encerrar()
        sons.encerrar()
        super.onDestroy()
    }

    // ---------- tela ----------

    private fun montarTela(): View {
        carcaca = CarcacaDrawable(TEMAS[indiceDaCor].carcaca, TEMAS[indiceDaCor].transparente)
        raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = carcaca
            setPadding(dp(22), dp(18), dp(22), dp(18))
        }
        tvStatus = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(COR_TITULO)
            typeface = Typeface.DEFAULT_BOLD
            isAccessibilityHeading = true
        }
        raiz.addView(tvStatus, LinearLayout.LayoutParams(MATCH, WRAP))

        // Faixa prateada de enfeite em cima da telinha (o leitor de tela ignora).
        val faixa = TextView(this).apply {
            text = "SUPER GAME 9999 in 1"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.DEFAULT_BOLD, Typeface.ITALIC)
            setTextColor(Color.parseColor("#2B2F33"))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#E3E6E8"), Color.parseColor("#A4A9AE"))
            ).apply { cornerRadius = dp(6).toFloat() }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        raiz.addView(faixa, LinearLayout.LayoutParams(MATCH, dp(26)).apply { setMargins(dp(10), dp(6), dp(10), dp(6)) })

        tabuleiro = TabuleiroView(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        raiz.addView(tabuleiro, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // Logo abaixo da telinha: três botões pequenos, redondos, no meio.
        // (começar ou pausar, ler o tabuleiro, dica). Velocidade, modo e cor se escolhem
        // antes de começar, com as setas, como nos aparelhos.
        btnPausar = botaoRedondo("Pausar", 54, BotaoRedondoDrawable.FORMA_NENHUMA) { alternarPausa() }
        val fileiraPequena = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        for ((botaoPequeno, rotulo) in listOf(
            btnPausar to "S/P",
            botaoRedondo("Ler tabuleiro", 54, BotaoRedondoDrawable.FORMA_NENHUMA) { lerTabuleiro() } to "LER",
            botaoRedondo("Dica", 54, BotaoRedondoDrawable.FORMA_NENHUMA) { dizerDica() } to "DICA"
        )) {
            val coluna = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            coluna.addView(botaoPequeno)
            coluna.addView(rotuloDecorativo(rotulo))
            fileiraPequena.addView(coluna, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(16), dp(6), dp(16), 0) })
        }
        raiz.addView(fileiraPequena, LinearLayout.LayoutParams(MATCH, WRAP))
        fileiraDaDivisao = fileiraPequena

        // Controles: quatro botões em cruz à esquerda e um botão grande de girar à direita.
        val lado = 60
        fun celulaDaCruz(botao: Button?): View =
            FrameLayout(this).apply { if (botao != null) addView(botao) }
        fun linhaDaCruz(a: View, b: View, c: View): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(a, LinearLayout.LayoutParams(dp(lado), dp(lado)))
                addView(b, LinearLayout.LayoutParams(dp(lado), dp(lado)))
                addView(c, LinearLayout.LayoutParams(dp(lado), dp(lado)))
            }
        val cima = botaoRedondo("Descer", lado, BotaoRedondoDrawable.FORMA_CIMA) {
            if (escolhendo) trocarSons() else jogar { jogo.descerComPonto() to TipoDeJogada.QUEDA }
        }
        val esquerda = botaoRedondo("Esquerda", lado, BotaoRedondoDrawable.FORMA_ESQUERDA) {
            if (escolhendo) trocarCor() else jogar { jogo.esquerda() to TipoDeJogada.LADO }
        }
        val direita = botaoRedondo("Direita", lado, BotaoRedondoDrawable.FORMA_DIREITA) {
            if (escolhendo) alternarVelocidade() else jogar { jogo.direita() to TipoDeJogada.LADO }
        }
        val baixo = botaoRedondo("Soltar", lado, BotaoRedondoDrawable.FORMA_BAIXO) {
            if (escolhendo) trocarModo(1) else jogar { jogo.soltar() to TipoDeJogada.SOLTAR }
        }
        val cruz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(linhaDaCruz(celulaDaCruz(null), celulaDaCruz(cima), celulaDaCruz(null)))
            addView(linhaDaCruz(celulaDaCruz(esquerda), celulaDaCruz(null), celulaDaCruz(direita)))
            addView(linhaDaCruz(celulaDaCruz(null), celulaDaCruz(baixo), celulaDaCruz(null)))
        }
        val girar = botaoRedondo("Girar", 118, BotaoRedondoDrawable.FORMA_GIRAR) {
            if (escolhendo) comecar() else jogar { jogo.girar() to TipoDeJogada.GIRO }
        }
        val controles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(cruz, LinearLayout.LayoutParams(0, WRAP, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
            addView(girar, LinearLayout.LayoutParams(dp(118), dp(118)).apply { setMargins(dp(8), 0, dp(8), 0) })
        }
        raiz.addView(controles, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })

        // O chanfro da carcaça fica na altura da divisão entre a telinha e os controles.
        raiz.viewTreeObserver.addOnGlobalLayoutListener {
            carcaca.yDaDivisao = fileiraDaDivisao.top - dp(10).toFloat()
        }
        aplicarTema()
        return raiz
    }

    private fun rotuloDecorativo(texto: String): TextView =
        TextView(this).apply {
            text = texto
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            rotulosDecorativos.add(this)
        }

    /** Botão redondo. O nome vai na descrição, que é o que o TalkBack lê. */
    private fun botaoRedondo(nome: String, tamanhoDp: Int, forma: Int, aoClicar: () -> Unit): Button =
        Button(this).apply {
            text = ""
            contentDescription = nome
            stateListAnimator = null
            minimumHeight = 0
            minimumWidth = 0
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(tamanhoDp), dp(tamanhoDp))
            setOnClickListener { aoClicar() }
            botoesRedondos.add(this to forma)
        }

    /** Pinta o aparelho com a cor escolhida: carcaça, botões e texto. */
    private fun aplicarTema() {
        val tema = TEMAS[indiceDaCor]
        carcaca.cor = tema.carcaca
        carcaca.transparente = tema.transparente
        raiz.invalidate()
        raiz.background.invalidateSelf()
        tvStatus.setTextColor(tema.texto)
        for ((botao, forma) in botoesRedondos) {
            botao.background = BotaoRedondoDrawable(tema.botao, tema.textoDoBotao, forma)
        }
        for (r in rotulosDecorativos) r.setTextColor(tema.texto)
        tabuleiro.invalidate()
    }

    private fun trocarSons() {
        indiceDosSons = (indiceDosSons + 1) % SonsTetris.PACOTES.size
        sons.pacote = indiceDosSons
        sons.tocar("girar")
        voz.falarJa("Sons: ${SonsTetris.PACOTES[indiceDosSons]}.")
    }

    private fun trocarCor() {
        indiceDaCor = (indiceDaCor + 1) % TEMAS.size
        aplicarTema()
        sons.tocar("clique")
        voz.falarJa("Cor: ${TEMAS[indiceDaCor].nome}.")
    }

    // ---------- jogo ----------

    private fun novaPartida(primeira: Boolean) {
        handler.removeCallbacks(passo)
        pausadoPeloJogador = false
        if (::btnPausar.isInitialized) btnPausar.contentDescription = "Pausar"
        jogo = Tetris(modo = modos[indiceDoModo])
        sons.tocar("nova")
        atualizar()
        val abertura = "Tetris, modo ${modos[indiceDoModo].nome}. Velocidade: ${nomeDaVelocidade()}. " + descricaoDaPeca()
        // a musiquinha toca primeiro; a voz e a queda esperam ela acabar
        handler.postDelayed({ voz.falar(abertura) }, 2300)
        handler.postDelayed({ guia() }, 3000)
        if (!primeira) tabuleiro.invalidate()
        handler.postDelayed({ agendarQueda() }, 2400)
    }

    /** Tela de escolha, como nos aparelhos "9999 em 1": Descer troca o número, Girar começa. */
    private fun escolherModo() {
        handler.removeCallbacksAndMessages(null)
        escolhendo = true
        pausadoPeloJogador = false
        btnPausar.contentDescription = "Começar"
        jogo = Tetris(modo = modos[indiceDoModo])
        atualizar()
        voz.falar(
            "Escolha como jogar. " + textoDoModo() +
                " Velocidade: ${nomeDaVelocidade()}. Cor: ${TEMAS[indiceDaCor].nome}. Sons: ${SonsTetris.PACOTES[indiceDosSons]}." +
                " Soltar troca o modo, Direita a velocidade, Esquerda a cor, Descer os sons." +
                " Girar ou Começar inicia o jogo."
        )
    }

    private fun textoDoModo(): String =
        "Modo ${indiceDoModo + 1} de ${modos.size}: ${modos[indiceDoModo].nome}, ${modos[indiceDoModo].explicacao}."

    private fun trocarModo(delta: Int) {
        indiceDoModo = (indiceDoModo + delta + modos.size) % modos.size
        sons.tocar("clique", 1f, 0.8f + 0.2f * indiceDoModo)
        jogo = Tetris(modo = modos[indiceDoModo])
        atualizar()
        voz.falarJa(textoDoModo())
    }

    private fun comecar() {
        escolhendo = false
        novaPartida(primeira = false)
    }

    private fun dizerDica() {
        if (escolhendo || jogo.fimDeJogo) return
        if (jogo.modo == ModoDeJogo.SEM_DICA) {
            voz.falar("Neste modo a dica não funciona. Você joga sem ajuda.")
            return
        }
        if (jogo.tipoAtual == TipoDePeca.BOMBA) {
            voz.falar("É a bomba. Solte onde houver mais blocos para destruir mais.")
            return
        }
        val d = jogo.dica() ?: return
        val girar = when (d.girosAMais) {
            0 -> "Sem girar"
            1 -> "Gire 1 vez"
            else -> "Gire ${d.girosAMais} vezes"
        }
        val colunas = if (d.primeiraColuna == d.ultimaColuna) "na coluna ${d.primeiraColuna + 1}"
        else "nas colunas ${d.primeiraColuna + 1} a ${d.ultimaColuna + 1}"
        val linhas = when (d.linhasFeitas) {
            0 -> ""
            1 -> " Faz uma linha."
            else -> " Faz ${d.linhasFeitas} linhas."
        }
        voz.falar("$girar, peça ${jogo.orientacaoDe(d.giros)}, $colunas.$linhas")
    }

    private fun alternarPausa() {
        if (jogo.fimDeJogo) {
            escolherModo()
            return
        }
        if (escolhendo) {
            comecar()
            return
        }
        pausadoPeloJogador = !pausadoPeloJogador
        btnPausar.contentDescription = if (pausadoPeloJogador) "Continuar" else "Pausar"
        voz.falar(if (pausadoPeloJogador) "Jogo pausado." else "Continuando.")
        agendarQueda()
    }

    private fun jogar(acao: () -> Pair<Lance, TipoDeJogada>) {
        if (pausadoPeloJogador) {
            voz.falar("O jogo está pausado. Toque em continuar.")
            return
        }
        if (jogo.fimDeJogo) {
            escolherModo() // como nos aparelhos: depois do fim, volta para a escolha
            return
        }
        val (lance, tipo) = acao()
        depoisDeJogar(lance, tipo)
        if (tipo == TipoDeJogada.SOLTAR || tipo == TipoDeJogada.QUEDA) agendarQueda() // recomeça a contagem
        // ao descer devagar, fala quantas linhas ainda faltam para a peça pousar
        if (tipo == TipoDeJogada.QUEDA && lance.moveu && !lance.travou) {
            voz.falarJa("${jogo.linhaDePouso() - jogo.linha}")
        }
    }

    private fun depoisDeJogar(lance: Lance, tipo: TipoDeJogada) {
        atualizar()
        if (lance.travou) {
            sons.tocar("travar")
            if (lance.explodiu) {
                sons.tocar("bomba")
                voz.falar(
                    if (lance.blocosDestruidos > 0) "Bomba! ${lance.blocosDestruidos} blocos destruídos. Tela limpa."
                    else "Bomba! Mas não havia nada para destruir."
                )
            }
            if (lance.linhasFeitas >= 4) {
                handler.postDelayed({ sons.tocar("quatro") }, 120)
            } else if (lance.linhasFeitas > 0) {
                handler.postDelayed({ sons.tocar("linha" + (if (lance.linhasFeitas == 1) "" else lance.linhasFeitas.toString())) }, 120)
            }
            if (lance.nivelSubiu) {
                handler.postDelayed({ sons.tocar("nivel") }, 650)
                voz.falar("Nível ${jogo.nivel}.")
            }
            if (lance.linhasFeitas > 0) {
                voz.falar(if (lance.linhasFeitas == 1) "Uma linha." else "${lance.linhasFeitas} linhas.")
            }
            if (lance.fim) {
                terminar()
            } else {
                handler.postDelayed({ sons.tocar("nascer", 0.7f) }, 300)
                handler.postDelayed({ guia() }, 450)
                if (velocidade <= 1) voz.falar(descricaoDaPeca())
                else if (jogo.tipoAtual == TipoDePeca.BOMBA) voz.falar("Bomba!")
            }
            return
        }
        if (!lance.moveu) {
            sons.tocar("bloqueado")
            if (tipo == TipoDeJogada.LADO) {
                val cs = jogo.celulasDaPeca().map { it.second }
                voz.falarJa(
                    if (cs.min() == 0) "parede esquerda"
                    else if (cs.max() == Tetris.COLUNAS - 1) "parede direita"
                    else "bloqueado"
                )
            }
            return
        }
        when (tipo) {
            TipoDeJogada.LADO -> {
                sons.naColuna("clique", jogo.colunaDoCentro())
                handler.postDelayed({ guia() }, 60)
                // a coluna, para dar para contar os passos; avisa quando não dá mais para ir adiante
                val aviso = when {
                    !jogo.podeMover(-1) && jogo.celulasDaPeca().minOf { it.second } == 0 -> ", parede esquerda"
                    !jogo.podeMover(1) && jogo.celulasDaPeca().maxOf { it.second } == Tetris.COLUNAS - 1 -> ", parede direita"
                    else -> ""
                }
                voz.falarJa("${jogo.colunaDoCentro() + 1}$aviso")
            }
            TipoDeJogada.GIRO -> {
                sons.naColuna("girar", jogo.colunaDoCentro())
                handler.postDelayed({ guia() }, 120)
                val colunas = jogo.celulasDaPeca().map { it.second }
                voz.falar("${jogo.orientacao()}, colunas ${colunas.min() + 1} a ${colunas.max() + 1}.")
            }
            TipoDeJogada.QUEDA -> {
                // som característico de cada descida, no lado da coluna da peça
                sons.naColuna("descer", jogo.colunaDoCentro(), 1f, 0.8f)
                if (velocidade == 0) handler.postDelayed({ guia() }, 90)
            }
            else -> {}
        }
    }

    /** O tom da guia diz a que altura a peça pousaria; o lado diz em que coluna. */
    private fun guia() {
        if (jogo.fimDeJogo) return
        sons.naColuna("guia", jogo.colunaDoCentro(), sons.tomDaAltura(jogo.alturaDoPouso()), 0.8f)
    }

    private fun terminar() {
        handler.removeCallbacks(passo)
        sons.tocar("fim")
        val recorde = prefs.getInt("tetris_recorde", 0)
        val novo = jogo.pontos > recorde
        if (novo) prefs.edit().putInt("tetris_recorde", jogo.pontos).apply()
        handler.postDelayed({
            voz.falar(
                "Fim de jogo. ${jogo.pontos} pontos, ${jogo.linhas} linhas." +
                    if (novo) " Novo recorde!" else " Seu recorde é $recorde."
            ) {
                // com leitor de tela, volta sozinho para a escolha; quem enxerga vê o placar até tocar
                if (jogo.fimDeJogo && !escolhendo && voz.leitorDeTelaLigado()) escolherModo()
            }
        }, 2200)
    }

    private fun descricaoDaPeca(): String =
        "Peça ${jogo.tipoAtual.nomeFalado}. Próxima, ${jogo.proxima.nomeFalado}."

    private fun lerTabuleiro() {
        if (escolhendo) {
            voz.falar("Escolha como jogar. " + textoDoModo() + " Velocidade: ${nomeDaVelocidade()}. Cor: ${TEMAS[indiceDaCor].nome}. Sons: ${SonsTetris.PACOTES[indiceDosSons]}.")
            return
        }
        voz.falar(
            "${jogo.pontos} pontos, ${jogo.linhas} linhas, nível ${jogo.nivel}. " + jogo.descreverTabuleiro() +
                " Próxima peça, ${jogo.proxima.nomeFalado}."
        )
        guia()
    }

    private fun atualizar() {
        val texto = if (escolhendo) {
            "Tetris. Escolha o modo. ${textoDoModo()}"
        } else {
            "Tetris, ${jogo.modo.nome}. Pontos: ${jogo.pontos}. Linhas: ${jogo.linhas}. Nível: ${jogo.nivel}." +
                if (jogo.fimDeJogo) " Fim de jogo." else ""
        }
        if (tvStatus.text.toString() != texto) tvStatus.text = texto
        tabuleiro.mostrar(jogo)
    }

    // ---------- velocidade ----------

    private fun intervalo(): Long {
        val base = when (velocidade) {
            1 -> 2000L
            2 -> 1000L
            else -> 500L
        }
        return max(120L, base - (jogo.nivel - 1) * base / 12)
    }

    private fun agendarQueda() {
        handler.removeCallbacks(passo)
        if (!escolhendo && !pausado && !pausadoPeloJogador && velocidade != 0 && !jogo.fimDeJogo) handler.postDelayed(passo, intervalo())
    }

    private fun nomeDaVelocidade(): String =
        when (velocidade) {
            0 -> "manual, a peça só desce quando você manda"
            1 -> "lenta"
            2 -> "média"
            else -> "rápida"
        }

    private fun alternarVelocidade() {
        velocidade = (velocidade + 1) % 4
        voz.falarJa("Velocidade: ${nomeDaVelocidade()}.")
        agendarQueda()
    }

    private fun dp(valor: Int): Int = (valor * resources.displayMetrics.density + 0.5f).toInt()

    // ---------- desenho ----------

    /** Desenha o tabuleiro, a sombra de onde a peça cai e a próxima peça. */
    private class TabuleiroView(contexto: Context) : View(contexto) {
        private var jogoAtual: Tetris? = null
        private val tinta = Paint(Paint.ANTI_ALIAS_FLAG)
        private val retangulo = RectF()

        fun mostrar(jogo: Tetris) {
            jogoAtual = jogo
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val jogo = jogoAtual ?: return
            val celula = min(width / (Tetris.COLUNAS + 6.4f), height / (Tetris.LINHAS + 1.8f))
            val margem = celula * 0.7f
            val larguraDoTabuleiro = celula * Tetris.COLUNAS
            val larguraDaTela = larguraDoTabuleiro + celula * 5
            val esquerda = (width - larguraDaTela) / 2f
            val topo = (height - celula * Tetris.LINHAS) / 2f
            val baixo = topo + celula * Tetris.LINHAS

            // Moldura preta em volta do visor.
            tinta.style = Paint.Style.FILL
            tinta.color = COR_MOLDURA
            retangulo.set(esquerda - margem, topo - margem, esquerda + larguraDaTela + margem, baixo + margem)
            canvas.drawRoundRect(retangulo, margem * 0.6f, margem * 0.6f, tinta)

            // Visor verde-oliva claro.
            tinta.color = COR_VISOR
            canvas.drawRect(esquerda, topo, esquerda + larguraDaTela, baixo, tinta)
            // linha que separa o tabuleiro do painel da próxima peça
            tinta.style = Paint.Style.STROKE
            tinta.strokeWidth = max(2f, celula / 8f)
            tinta.color = COR_BLOCO
            canvas.drawLine(esquerda + larguraDoTabuleiro, topo, esquerda + larguraDoTabuleiro, baixo, tinta)

            // blocos apagados, quase invisíveis, e blocos acesos
            for (l in 0 until Tetris.LINHAS) {
                for (c in 0 until Tetris.COLUNAS) {
                    quadrado(canvas, esquerda, topo, celula, l, c, aceso = jogo.celula(l, c) != 0)
                }
            }
            if (!jogo.fimDeJogo) {
                val bomba = jogo.tipoAtual == TipoDePeca.BOMBA
                for ((l, c) in jogo.celulasDaPeca()) {
                    if (bomba) bombaNaTela(canvas, esquerda, topo, celula, l, c)
                    else quadrado(canvas, esquerda, topo, celula, l, c, aceso = true)
                }
            }

            // próxima peça, ao lado
            val xProxima = esquerda + larguraDoTabuleiro + celula
            for ((l, c) in jogo.proxima.celulas(0)) quadrado(canvas, xProxima, topo + celula, celula, l, c, aceso = true)
        }

        /** A bomba é um bloco só com um X, para quem enxerga distinguir. */
        private fun bombaNaTela(canvas: Canvas, x0: Float, y0: Float, celula: Float, l: Int, c: Int) {
            val x = x0 + c * celula
            val y = y0 + l * celula
            tinta.style = Paint.Style.STROKE
            tinta.strokeWidth = max(2f, celula / 6f)
            tinta.color = COR_BLOCO
            canvas.drawRect(x + 2, y + 2, x + celula - 2, y + celula - 2, tinta)
            canvas.drawLine(x + 2, y + 2, x + celula - 2, y + celula - 2, tinta)
            canvas.drawLine(x + celula - 2, y + 2, x + 2, y + celula - 2, tinta)
        }

        /** Bloco do visor: borda quadrada, um espaço e o miolo cheio. Apagado, fica quase invisível (10%). */
        private fun quadrado(canvas: Canvas, x0: Float, y0: Float, celula: Float, l: Int, c: Int, aceso: Boolean) {
            val x = x0 + c * celula
            val y = y0 + l * celula
            tinta.color = COR_BLOCO
            tinta.alpha = if (aceso) 255 else 26
            tinta.style = Paint.Style.STROKE
            tinta.strokeWidth = max(1.5f, celula * 0.12f)
            val e = celula * 0.12f
            canvas.drawRect(x + e, y + e, x + celula - e, y + celula - e, tinta)
            tinta.style = Paint.Style.FILL
            val m = celula * 0.34f
            canvas.drawRect(x + m, y + m, x + celula - m, y + celula - m, tinta)
            tinta.alpha = 255
        }
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        private val COR_FUNDO = Color.parseColor("#0D1B2A")
        private val COR_TITULO = Color.parseColor("#FFD54F")
        private val COR_BOTAO = Color.parseColor("#3949AB")

        private val COR_VISOR = Color.parseColor("#9EAD86")
        private val COR_BLOCO = Color.parseColor("#1F2A10")
        private val COR_MOLDURA = Color.parseColor("#0F0F0F")

        private fun escuro(cor: Int): Boolean = 0.299 * Color.red(cor) + 0.587 * Color.green(cor) + 0.114 * Color.blue(cor) < 140

        private class Tema(val nome: String, val carcaca: Int, val botao: Int, val transparente: Boolean = false) {
            val texto: Int get() = if (escuro(carcaca)) Color.WHITE else Color.parseColor("#1A1A1A")
            val textoDoBotao: Int get() = if (escuro(botao)) Color.WHITE else Color.parseColor("#1A1A1A")
        }

        private val AMARELO_BOTAO = Color.parseColor("#FBC02D")
        private val TEMAS = listOf(
            Tema("azul", Color.parseColor("#1E4DB7"), AMARELO_BOTAO),
            Tema("cinza", Color.parseColor("#9AA0A6"), AMARELO_BOTAO),
            Tema("preto", Color.parseColor("#1B1B1B"), AMARELO_BOTAO),
            Tema("vermelho", Color.parseColor("#C62828"), AMARELO_BOTAO),
            Tema("amarelo", Color.parseColor("#F9D71C"), Color.parseColor("#C62828")),
            Tema("verde translúcido", Color.parseColor("#1F9E78"), AMARELO_BOTAO),
            Tema("transparente", Color.parseColor("#CFDDE2"), AMARELO_BOTAO, transparente = true)
        )
    }
}
