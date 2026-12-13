package br.cacheta

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.PixelFormat
import android.graphics.ColorFilter
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import br.cacheta.regras.Lance
import br.cacheta.regras.Tetris
import br.cacheta.regras.ModoDeJogo
import br.cacheta.regras.TipoDePeca
import kotlin.math.max
import kotlin.random.Random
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
    private lateinit var btnVelocidade: Button
    private lateinit var btnPausar: Button
    private var pausadoPeloJogador = false
    private lateinit var raiz: LinearLayout
    private val todosOsBotoes = ArrayList<Button>()
    private var indiceDaCor: Int
        get() = prefs.getInt("tetris_cor", 0).coerceIn(0, TEMAS.size - 1)
        set(valor) = prefs.edit().putInt("tetris_cor", valor).apply()
    private var escolhendo = false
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
        raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COR_FUNDO)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        tvStatus = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(COR_TITULO)
            typeface = Typeface.DEFAULT_BOLD
            isAccessibilityHeading = true
        }
        raiz.addView(tvStatus, LinearLayout.LayoutParams(MATCH, WRAP))

        btnPausar = botao("Pausar", 40) { alternarPausa() }

        tabuleiro = TabuleiroView(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        raiz.addView(tabuleiro, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // Logo abaixo da telinha, como no minigame: três botões pequenos lado a lado
        // (começar ou pausar, velocidade, som).
        btnVelocidade = botao(rotuloDaVelocidade(), 44) { alternarVelocidade() }
        raiz.addView(linha(btnPausar, btnVelocidade, botao("Dica", 44) { dizerDica() }))

        // Área de jogo, sempre nos mesmos lugares: três setas embaixo à esquerda,
        // "Soltar" em cima delas e o "Girar" sozinho do lado direito.
        val esquerdaDaTela = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        esquerdaDaTela.addView(
            linha(botao("Descer", 72) { if (escolhendo) comecar() else jogar { jogo.descerComPonto() to TipoDeJogada.QUEDA } })
        )
        esquerdaDaTela.addView(
            linha(
                botao("Esquerda", 110) { if (escolhendo) trocarModo(-1) else jogar { jogo.esquerda() to TipoDeJogada.LADO } },
                botao("Soltar", 110) { if (escolhendo) trocarModo(1) else jogar { jogo.soltar() to TipoDeJogada.SOLTAR } },
                botao("Direita", 110) { if (escolhendo) trocarModo(1) else jogar { jogo.direita() to TipoDeJogada.LADO } }
            )
        )
        val direitaDaTela = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        direitaDaTela.addView(linha(botao("Girar", 186) { if (escolhendo) comecar() else jogar { jogo.girar() to TipoDeJogada.GIRO } }))
        val areaDeJogo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        areaDeJogo.addView(esquerdaDaTela, LinearLayout.LayoutParams(0, WRAP, 3f))
        areaDeJogo.addView(direitaDaTela, LinearLayout.LayoutParams(0, WRAP, 2f))
        raiz.addView(areaDeJogo, LinearLayout.LayoutParams(MATCH, WRAP))

        // Mais embaixo ainda, bem pequenos.
        raiz.addView(
            linha(
                botao("Ler tabuleiro", 40) { lerTabuleiro() },
                botao("Dizer peça", 40) { dizerPeca() },
                botao("Nova partida", 40) { escolherModo() },
                botao("Voltar", 40) { finish() },
                botao("Cor", 40) { trocarCor() }
            )
        )
        aplicarTema()
        return raiz
    }

    private fun linha(vararg botoes: Button): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for (b in botoes) addView(b)
        }

    private fun botao(rotulo: String, alturaDp: Int, aoClicar: () -> Unit): Button =
        Button(this).apply {
            text = rotulo
            isAllCaps = false
            stateListAnimator = null
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (alturaDp >= 100) 20f else if (alturaDp >= 70) 22f else if (alturaDp >= 50) 14f else 12f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(TEMAS[indiceDaCor].textoDoBotao)
            minimumHeight = 0
            minimumWidth = 0
            setPadding(dp(2), 0, dp(2), 0)
            background = GradientDrawable().apply {
                setColor(COR_BOTAO)
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(alturaDp), 1f).apply { setMargins(dp(3), dp(4), dp(3), dp(0)) }
            setOnClickListener { aoClicar() }
            todosOsBotoes.add(this)
        }

    /** Pinta o aparelho com a cor escolhida: carcaça, botões e texto. */
    private fun aplicarTema() {
        val tema = TEMAS[indiceDaCor]
        raiz.background = if (tema.transparente) CircuitosDrawable(tema.carcaca) else GradientDrawable().apply { setColor(tema.carcaca) }
        tvStatus.setTextColor(tema.texto)
        for (b in todosOsBotoes) {
            b.background = GradientDrawable().apply {
                setColor(tema.botao)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(2), escurecer(tema.botao))
            }
            b.setTextColor(tema.textoDoBotao)
        }
        tabuleiro.invalidate()
    }

    private fun trocarCor() {
        indiceDaCor = (indiceDaCor + 1) % TEMAS.size
        aplicarTema()
        sons.tocar("clique")
        voz.falarJa("Cor: ${TEMAS[indiceDaCor].nome}")
    }

    private fun escurecer(cor: Int): Int =
        Color.rgb((Color.red(cor) * 0.6f).toInt(), (Color.green(cor) * 0.6f).toInt(), (Color.blue(cor) * 0.6f).toInt())

    // ---------- jogo ----------

    private fun novaPartida(primeira: Boolean) {
        handler.removeCallbacks(passo)
        pausadoPeloJogador = false
        if (::btnPausar.isInitialized) btnPausar.text = "Pausar"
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
        btnPausar.text = "Começar"
        jogo = Tetris(modo = modos[indiceDoModo])
        atualizar()
        voz.falar(
            "Escolha o modo. " + textoDoModo() +
                " Soltar ou Direita troca de modo, Esquerda volta. Girar, Descer ou Começar inicia o jogo."
        )
    }

    private fun textoDoModo(): String =
        "Modo ${indiceDoModo + 1} de ${modos.size}: ${modos[indiceDoModo].nome}, ${modos[indiceDoModo].explicacao}."

    private fun trocarModo(delta: Int) {
        indiceDoModo = (indiceDoModo + delta + modos.size) % modos.size
        sons.tocar("clique", 1f, 0.8f + 0.2f * indiceDoModo)
        jogo = Tetris(modo = modos[indiceDoModo])
        atualizar()
        voz.falar(textoDoModo())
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
        if (escolhendo) {
            comecar()
            return
        }
        pausadoPeloJogador = !pausadoPeloJogador
        btnPausar.text = if (pausadoPeloJogador) "Continuar" else "Pausar"
        voz.falar(if (pausadoPeloJogador) "Jogo pausado." else "Continuando.")
        agendarQueda()
    }

    private fun jogar(acao: () -> Pair<Lance, TipoDeJogada>) {
        if (pausadoPeloJogador) {
            voz.falar("O jogo está pausado. Toque em continuar.")
            return
        }
        if (jogo.fimDeJogo) {
            voz.falar("O jogo acabou. Toque em nova partida para jogar de novo.")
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
        handler.postDelayed({ voz.falar(
            "Fim de jogo. ${jogo.pontos} pontos, ${jogo.linhas} linhas." +
                if (novo) " Novo recorde!" else " Seu recorde é $recorde."
        ) }, 2200)
    }

    private fun dizerPeca() {
        voz.falar(descricaoDaPeca() + " " + (if (jogo.fimDeJogo) "O jogo acabou." else ""))
        guia()
    }

    private fun descricaoDaPeca(): String =
        "Peça ${jogo.tipoAtual.nomeFalado}. Próxima, ${jogo.proxima.nomeFalado}."

    private fun lerTabuleiro() {
        voz.falar("${jogo.pontos} pontos, ${jogo.linhas} linhas, nível ${jogo.nivel}. " + jogo.descreverTabuleiro())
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

    private fun rotuloDaVelocidade(): String =
        when (velocidade) {
            0 -> "Velocidade: manual"
            1 -> "Velocidade: lenta"
            2 -> "Velocidade: média"
            else -> "Velocidade: rápida"
        }

    private fun alternarVelocidade() {
        velocidade = (velocidade + 1) % 4
        btnVelocidade.text = rotuloDaVelocidade()
        voz.falar("Velocidade: ${nomeDaVelocidade()}.")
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
            val celula = min(width / (Tetris.COLUNAS + 6.8f), height / (Tetris.LINHAS + 1.8f))
            val margem = celula * 0.9f
            val larguraDoTabuleiro = celula * Tetris.COLUNAS
            val larguraDaTela = larguraDoTabuleiro + celula * 5
            val esquerda = (width - larguraDaTela) / 2f
            val topo = (height - celula * Tetris.LINHAS) / 2f
            val baixo = topo + celula * Tetris.LINHAS

            // Moldura clara em volta da telinha, com quadradinhos de enfeite nos lados, como no aparelho.
            tinta.style = Paint.Style.FILL
            tinta.color = COR_MOLDURA
            retangulo.set(esquerda - margem, topo - margem, esquerda + larguraDaTela + margem, baixo + margem)
            canvas.drawRoundRect(retangulo, margem, margem, tinta)
            tinta.style = Paint.Style.STROKE
            tinta.strokeWidth = max(1.5f, celula / 12f)
            tinta.color = COR_ENFEITE
            val lado = celula * 0.45f
            var y = topo
            while (y + lado < baixo) {
                canvas.drawRect(esquerda - margem * 0.7f, y, esquerda - margem * 0.7f + lado, y + lado, tinta)
                canvas.drawRect(esquerda + larguraDaTela + margem * 0.7f - lado, y, esquerda + larguraDaTela + margem * 0.7f, y + lado, tinta)
                y += celula * 1.6f
            }

            // Aparência simples, de visor de jogo antigo: fundo claro e blocos escuros, sem cores.
            tinta.style = Paint.Style.FILL
            tinta.color = COR_VISOR
            canvas.drawRect(esquerda, topo, esquerda + larguraDaTela, baixo, tinta)
            tinta.style = Paint.Style.STROKE
            tinta.strokeWidth = max(2f, celula / 8f)
            tinta.color = COR_BLOCO
            canvas.drawRect(esquerda, topo, esquerda + larguraDoTabuleiro, baixo, tinta)

            for (l in 0 until Tetris.LINHAS) {
                for (c in 0 until Tetris.COLUNAS) {
                    if (jogo.celula(l, c) != 0) quadrado(canvas, esquerda, topo, celula, l, c)
                }
            }
            if (!jogo.fimDeJogo) {
                val bomba = jogo.tipoAtual == TipoDePeca.BOMBA
                for ((l, c) in jogo.celulasDaPeca()) {
                    if (bomba) bombaNaTela(canvas, esquerda, topo, celula, l, c)
                    else quadrado(canvas, esquerda, topo, celula, l, c)
                }
            }

            // próxima peça, ao lado
            val xProxima = esquerda + larguraDoTabuleiro + celula
            for ((l, c) in jogo.proxima.celulas(0)) quadrado(canvas, xProxima, topo + celula, celula, l, c)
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

        private fun quadrado(canvas: Canvas, x0: Float, y0: Float, celula: Float, l: Int, c: Int) {
            val x = x0 + c * celula
            val y = y0 + l * celula
            retangulo.set(x + 1, y + 1, x + celula - 1, y + celula - 1)
            tinta.style = Paint.Style.FILL
            tinta.color = COR_BLOCO
            canvas.drawRect(retangulo, tinta)
            // um furo claro no meio, como nos blocos dos visores antigos
            tinta.color = COR_VISOR
            val m = celula * 0.3f
            canvas.drawRect(x + m, y + m, x + celula - m, y + celula - m, tinta)
        }
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        private val COR_FUNDO = Color.parseColor("#0D1B2A")
        private val COR_TITULO = Color.parseColor("#FFD54F")
        private val COR_BOTAO = Color.parseColor("#3949AB")

        private val COR_VISOR = Color.parseColor("#B7C48E")
        private val COR_BLOCO = Color.parseColor("#1F2A10")
        private val COR_MOLDURA = Color.parseColor("#E6ECEE")
        private val COR_ENFEITE = Color.parseColor("#9AA7AB")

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

/** Fundo do aparelho transparente: dá para ver a plaquinha de circuito por dentro. */
private class CircuitosDrawable(private val fundo: Int) : Drawable() {
    private val tinta = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val sorteio = Random(5)
        tinta.style = Paint.Style.FILL
        tinta.color = fundo
        canvas.drawRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), tinta)
        // trilhas do circuito: linhas que andam na horizontal e na vertical
        tinta.style = Paint.Style.STROKE
        tinta.strokeWidth = max(2f, w / 150f)
        tinta.color = Color.parseColor("#6BA38C")
        repeat(26) {
            var x = sorteio.nextFloat() * w
            var y = sorteio.nextFloat() * h
            var horizontal = sorteio.nextBoolean()
            repeat(3) {
                val tamanho = (0.05f + 0.18f * sorteio.nextFloat()) * (if (horizontal) w else h) * (if (sorteio.nextBoolean()) 1 else -1)
                val x2 = if (horizontal) (x + tamanho).coerceIn(0f, w) else x
                val y2 = if (horizontal) y else (y + tamanho).coerceIn(0f, h)
                canvas.drawLine(x, y, x2, y2, tinta)
                x = x2
                y = y2
                horizontal = !horizontal
            }
            tinta.style = Paint.Style.FILL
            canvas.drawCircle(x, y, w / 90f, tinta)
            tinta.style = Paint.Style.STROKE
        }
        // dois chips escuros
        tinta.style = Paint.Style.FILL
        tinta.color = Color.parseColor("#33403B")
        canvas.drawRect(w * 0.12f, h * 0.55f, w * 0.30f, h * 0.60f, tinta)
        canvas.drawRect(w * 0.66f, h * 0.20f, w * 0.88f, h * 0.25f, tinta)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
