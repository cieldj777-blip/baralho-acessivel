package br.cacheta

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import br.cacheta.regras.Carta
import br.cacheta.regras.Computador
import br.cacheta.regras.Fase
import br.cacheta.regras.Naipe
import br.cacheta.regras.Partida
import br.cacheta.regras.Regras
import br.cacheta.regras.Resultado

/**
 * Tela do jogo: você contra o computador.
 *
 * Feita com componentes nativos do Android (e não Compose) porque, segundo o guia do
 * Dominó G, é assim que se consegue levar o foco do TalkBack de forma confiável.
 *
 * Ordem de leitura (de cima para baixo): situação, coringa, mesa, computador, seus jogos,
 * título "Suas cartas", suas cartas, botões de ação.
 */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val diag = Diagnostico()
    private lateinit var voz: Voz

    private lateinit var partida: Partida
    private var proximoInicio = 0
    private var travada = false
    private var ocupado = false
    private var comCoringa = true
    private var tokenFoco = 0

    private val selecionadas = LinkedHashSet<Carta>()
    private val botoesDeCarta = HashMap<Carta, Button>()

    private lateinit var tvStatus: TextView
    private lateinit var tvCoringa: TextView
    private lateinit var tvMesa: TextView
    private lateinit var tvComputador: TextView
    private lateinit var tvMeusJogos: TextView
    private lateinit var tvTituloMao: TextView
    private lateinit var gridMao: GridLayout
    private lateinit var btnComprar: Button
    private lateinit var btnPegar: Button
    private lateinit var btnBaixar: Button
    private lateinit var btnDescartar: Button
    private lateinit var btnNova: Button
    private lateinit var btnDiag: Button
    private lateinit var btnCompartilhar: Button
    private lateinit var btnMenu: Button
    private lateinit var tvTituloMenu: TextView
    private lateinit var menu: LinearLayout
    private lateinit var telaDeJogo: LinearLayout

    private val humano get() = partida.jogadores[0]
    private val computador get() = partida.jogadores[1]

    // ---------- ciclo de vida ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voz = Voz(this, diag)
        setContentView(montarTela())
        mostrarMenu()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        voz.encerrar()
        super.onDestroy()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (menu.visibility == View.VISIBLE) {
            super.onBackPressed() // no menu, voltar fecha o aplicativo
            return
        }
        AlertDialog.Builder(this)
            .setMessage("Deseja voltar ao menu?")
            .setPositiveButton("Sim") { _, _ -> mostrarMenu() }
            .setNegativeButton("Não", null)
            .show()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            tokenFoco++ // a pessoa tocou: pare de devolver o foco
            diag.registrar("toque na tela")
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_HOVER_ENTER) {
            tokenFoco++ // exploração por toque do TalkBack
            diag.registrar("exploração por toque")
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    // ---------- montagem da tela ----------

    private fun montarTela(): View {
        val conteudo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }

        // Registra para onde o TalkBack leva o foco (só quando o diagnóstico está ligado).
        conteudo.setAccessibilityDelegate(object : View.AccessibilityDelegate() {
            override fun onRequestSendAccessibilityEvent(
                host: ViewGroup,
                child: View,
                event: AccessibilityEvent
            ): Boolean {
                if (diag.ativo && event.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) {
                    val nome = child.contentDescription ?: (child as? TextView)?.text ?: child.javaClass.simpleName
                    diag.registrar("foco do TalkBack: $nome")
                }
                return super.onRequestSendAccessibilityEvent(host, child, event)
            }
        })

        tvStatus = texto(20f, negrito = true)
        tvCoringa = texto()
        tvMesa = texto()
        tvComputador = texto()
        tvMeusJogos = texto()
        tvTituloMao = texto(20f, negrito = true, titulo = true).apply { text = "Suas cartas" }

        gridMao = GridLayout(this).apply { columnCount = 5 }

        btnComprar = botaoAcao("Comprar do bolo") { comprarDoBolo() }
        btnPegar = botaoAcao("Pegar descarte") { pegarDescarte() }
        btnBaixar = botaoAcao("Baixar jogo com as cartas selecionadas") { baixarJogo() }
        btnDescartar = botaoAcao("Descartar a carta selecionada") { descartar() }
        btnNova = botaoAcao("Nova partida") { novaPartida() }
        btnDiag = botaoAcao("Registrar o foco do TalkBack: desligado") { alternarDiagnostico() }
        btnCompartilhar = botaoAcao("Compartilhar relatório do foco") { compartilharRelatorio() }

        btnMenu = botaoAcao("Trocar de jogo") { mostrarMenu() }
        tvTituloMenu = texto(24f, negrito = true, titulo = true).apply { text = "Escolha o jogo" }
        val btnCacheta = botaoAcao("Jogar cacheta, com coringa") { iniciarJogo(true) }
        val btnPife = botaoAcao("Jogar pife, sem coringa") { iniciarJogo(false) }

        menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tvTituloMenu)
            addView(btnCacheta)
            addView(btnPife)
        }

        telaDeJogo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (visao in listOf(tvStatus, tvCoringa, tvMesa, tvComputador, tvMeusJogos, tvTituloMao, gridMao)) {
            telaDeJogo.addView(visao, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        for (botao in listOf(btnComprar, btnPegar, btnBaixar, btnDescartar, btnNova, btnMenu, btnDiag, btnCompartilhar)) {
            telaDeJogo.addView(botao)
        }
        for (botao in listOf(btnComprar, btnPegar, btnBaixar, btnDescartar, btnNova, btnMenu, btnCompartilhar)) {
            botao.visibility = View.GONE
        }
        telaDeJogo.visibility = View.GONE

        conteudo.addView(menu, LinearLayout.LayoutParams(MATCH, WRAP))
        conteudo.addView(telaDeJogo, LinearLayout.LayoutParams(MATCH, WRAP))

        return ScrollView(this).apply {
            setBackgroundColor(COR_FUNDO)
            isFillViewport = true
            addView(conteudo)
        }
    }

    private fun texto(tamanho: Float = 18f, negrito: Boolean = false, titulo: Boolean = false): TextView =
        TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, tamanho)
            setTextColor(if (negrito || titulo) COR_TITULO else COR_TEXTO)
            if (negrito) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(8), 0, dp(8))
            if (titulo) isAccessibilityHeading = true
        }

    private fun botaoAcao(rotulo: String, aoClicar: () -> Unit): Button =
        Button(this).apply {
            text = rotulo
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(Color.WHITE)
            minimumHeight = dp(56)
            background = fundo(COR_BOTAO, Color.WHITE, 2)
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) }
            setOnClickListener { aoClicar() }
        }

    private fun fundo(cor: Int, borda: Int, espessuraDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(cor)
            cornerRadius = dp(10).toFloat()
            setStroke(dp(espessuraDp), borda)
        }

    // ---------- menu ----------

    private fun mostrarMenu() {
        diag.registrar("ação: menu")
        visivel(telaDeJogo, false)
        visivel(menu, true)
        focar(tvTituloMenu)
    }

    private fun iniciarJogo(cacheta: Boolean) {
        comCoringa = cacheta
        proximoInicio = 0
        visivel(menu, false)
        visivel(telaDeJogo, true)
        novaPartida()
    }

    // ---------- partida ----------

    private fun novaPartida() {
        partida = Partida(
            listOf("Você", "Computador"), proximoInicio, kotlin.random.Random.Default, 0, comCoringa
        )
        proximoInicio = 1 - proximoInicio
        travada = false
        selecionadas.clear()
        botoesDeCarta.clear()
        gridMao.removeAllViews()
        diag.registrar("ação: nova partida")

        val coringa = partida.coringa
        var fala = if (coringa != null) {
            "Nova partida de cacheta. O coringa é ${coringa.nomeFalado}. "
        } else {
            "Nova partida de pife. Não há coringa. "
        }
        fala += "Você recebeu ${Regras.CARTAS_POR_JOGADOR} cartas."
        if (partida.vezDe !== humano) {
            fala += " " + jogarComputador().joinToString(" ")
        }
        atualizar()
        fala += fraseDaVez()
        anunciar(fala) { focar(if (fimDeJogo()) tvStatus else tvTituloMao) }
    }

    private fun comprarDoBolo() {
        if (ocupado || !suaVez() || partida.fase != Fase.COMPRAR) return
        diag.registrar("ação: comprar do bolo")
        resolverCompra(partida.comprarDoBolo())
    }

    private fun pegarDescarte() {
        if (ocupado || !suaVez() || partida.fase != Fase.COMPRAR) return
        diag.registrar("ação: pegar descarte")
        resolverCompra(partida.pegarDescarte())
    }

    private fun resolverCompra(resultado: Resultado) {
        atualizar()
        // Depois de comprar, o foco vai para a própria carta comprada.
        anunciar(resultado.mensagem) {
            if (resultado.ok) focar(resultado.carta?.let { botoesDeCarta[it] })
        }
    }

    private fun baixarJogo() {
        if (ocupado || !suaVez() || partida.fase != Fase.JOGAR) return
        diag.registrar("ação: baixar jogo")
        val cartas = humano.mao.filter { it in selecionadas }
        if (cartas.size < Regras.MINIMO_DO_JOGO) {
            anunciar("Selecione pelo menos três cartas para formar um jogo.") {}
            return
        }
        val resultado = partida.baixarJogo(cartas)
        if (!resultado.ok) {
            anunciar(resultado.mensagem) {}
            return
        }
        selecionadas.clear()
        atualizar()
        // As cartas baixadas somem da mão e o TalkBack se perde: volta para o título.
        anunciar(resultado.mensagem) { focar(if (fimDeJogo()) tvStatus else tvTituloMao) }
    }

    private fun descartar() {
        if (ocupado || !suaVez() || partida.fase != Fase.JOGAR) return
        diag.registrar("ação: descartar")
        val escolhidas = humano.mao.filter { it in selecionadas }
        if (escolhidas.size != 1) {
            anunciar("Selecione uma única carta para descartar.") {}
            return
        }
        val resultado = partida.descartar(escolhidas[0])
        if (!resultado.ok) {
            anunciar(resultado.mensagem) {}
            return
        }
        selecionadas.clear()

        val falas = mutableListOf(resultado.mensagem)
        if (partida.vencedor == null) falas += jogarComputador()
        atualizar()
        anunciar(falas.joinToString(" ") + fraseDaVez()) {
            focar(if (fimDeJogo()) tvStatus else tvTituloMao)
        }
    }

    /** Joga a vez do computador e devolve o que ele fez. Se ele travar, a partida termina empatada. */
    private fun jogarComputador(): List<String> {
        val falas = Computador.jogarVez(partida).toMutableList()
        if (partida.vencedor == null && partida.vezDe !== humano) {
            travada = true
            falas += "Não há mais cartas para continuar. A partida terminou empatada."
        }
        return falas
    }

    private fun aoTocarCarta(carta: Carta) {
        diag.registrar("toque na carta ${carta.nomeFalado}")
        if (ocupado || fimDeJogo()) return
        if (!suaVez() || partida.fase != Fase.JOGAR) {
            anunciar("Primeiro compre do bolo ou pegue o descarte.") {}
            return
        }
        val botao = botoesDeCarta[carta] ?: return
        if (carta in selecionadas) {
            selecionadas.remove(carta)
            marcar(botao, carta, false)
            voz.falar("Desmarcada.")
        } else {
            selecionadas.add(carta)
            marcar(botao, carta, true)
        }
    }

    // ---------- atualização da tela ----------

    private fun suaVez(): Boolean = !fimDeJogo() && partida.vezDe === humano

    private fun fimDeJogo(): Boolean = partida.vencedor != null || travada

    private fun fraseDaVez(): String =
        if (fimDeJogo()) "" else " Sua vez. Compre do bolo ou pegue o descarte."

    private fun textoDaSituacao(): String =
        when {
            partida.vencedor === humano -> "Fim de jogo. Você ganhou!"
            partida.vencedor != null -> "Fim de jogo. O computador ganhou."
            travada -> "Fim de jogo. Empate."
            partida.fase == Fase.COMPRAR -> "Sua vez. Compre do bolo ou pegue o descarte."
            else -> "Selecione cartas e baixe um jogo, ou descarte uma carta."
        }

    /** Atualiza só o que mudou. Reescrever itens iguais faz o TalkBack largar o foco. */
    private fun atualizar() {
        val topo = partida.topoDoDescarte
        definir(tvStatus, textoDaSituacao())
        val coringa = partida.coringa
        definir(
            tvCoringa,
            if (coringa != null) "Cacheta. Coringa: ${coringa.nomeFalado}" else "Pife, sem coringa"
        )
        definir(
            tvMesa,
            "Descarte: ${topo?.nomeFalado ?: "vazio"}. Bolo: ${plural(partida.cartasNoBolo, "carta", "cartas")}."
        )
        definir(
            tvComputador,
            "Computador, ${plural(computador.mao.size, "carta", "cartas")} na mão. " +
                "Jogos na mesa: ${descreverJogos(computador.jogosNaMesa)}"
        )
        definir(tvMeusJogos, "Seus jogos na mesa: ${descreverJogos(humano.jogosNaMesa)}")
        atualizarMao()

        val vez = suaVez()
        visivel(btnComprar, vez && partida.fase == Fase.COMPRAR)
        visivel(btnPegar, vez && partida.fase == Fase.COMPRAR && topo != null)
        visivel(btnBaixar, vez && partida.fase == Fase.JOGAR)
        visivel(btnDescartar, vez && partida.fase == Fase.JOGAR)
        visivel(btnNova, fimDeJogo())
        visivel(btnMenu, fimDeJogo())
        if (topo != null) definir(btnPegar, "Pegar descarte: ${topo.nomeFalado}")
        visivel(btnCompartilhar, diag.temRegistros)
    }

    /** Mantém um botão fixo para cada carta: só entra quem chegou e só sai quem foi embora. */
    private fun atualizarMao() {
        val desejadas = partida.maoOrdenada(humano)

        for (carta in botoesDeCarta.keys.filter { it !in desejadas }) {
            botoesDeCarta.remove(carta)?.let { gridMao.removeView(it) }
            selecionadas.remove(carta)
        }
        for (carta in desejadas) {
            if (carta !in botoesDeCarta) botoesDeCarta[carta] = criarBotaoDeCarta(carta)
        }

        val esperado = desejadas.map { botoesDeCarta.getValue(it) }
        val atual = (0 until gridMao.childCount).map { gridMao.getChildAt(it) }
        if (atual != esperado) {
            gridMao.removeAllViews()
            for (botao in esperado) gridMao.addView(botao)
        }
    }

    private fun criarBotaoDeCarta(carta: Carta): Button =
        Button(this).apply {
            isAllCaps = false
            text = "${rotuloDoValor(carta.valor)}\n${simboloDoNaipe(carta.naipe)}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 0)
            minimumHeight = dp(84)
            minimumWidth = 0
            contentDescription = descricaoDaCarta(carta)
            layoutParams = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                height = WRAP
                setMargins(dp(3), dp(3), dp(3), dp(3))
                setGravity(Gravity.FILL_HORIZONTAL)
            }
            setOnClickListener { aoTocarCarta(carta) }
            estilizar(this, carta, false)
        }

    private fun descricaoDaCarta(carta: Carta): String =
        carta.nomeFalado + if (carta == partida.coringa) ", coringa" else ""

    private fun marcar(botao: Button, carta: Carta, selecionada: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            // Só diz "selecionada" quando está selecionada: sem ruído nas outras cartas.
            botao.stateDescription = if (selecionada) "selecionada" else null
        } else {
            botao.contentDescription = descricaoDaCarta(carta) + if (selecionada) ", selecionada" else ""
        }
        estilizar(botao, carta, selecionada)
    }

    private fun estilizar(botao: Button, carta: Carta, selecionada: Boolean) {
        val vermelho = carta.naipe == Naipe.OUROS || carta.naipe == Naipe.COPAS
        botao.setTextColor(if (vermelho) COR_VERMELHO else Color.BLACK)
        val borda = if (carta == partida.coringa) COR_CORINGA else COR_BORDA
        botao.background = if (selecionada) {
            fundo(COR_SELECAO, Color.WHITE, 4)
        } else {
            fundo(Color.WHITE, borda, if (carta == partida.coringa) 4 else 2)
        }
    }

    // ---------- foco e voz ----------

    /** Fala o texto e só depois de a voz terminar chama [depois]. Enquanto isso, ignora toques. */
    private fun anunciar(texto: String, depois: () -> Unit) {
        ocupado = true
        voz.falar(texto) {
            ocupado = false
            depois()
        }
    }

    /**
     * Leva o foco do TalkBack até [alvo]. O pedido é repetido porque o TalkBack às vezes ignora
     * o primeiro; se a pessoa tocar ou explorar a tela nesse meio-tempo, os pedidos param.
     */
    private fun focar(alvo: View?) {
        if (alvo == null || !voz.leitorDeTelaLigado()) return
        val meu = ++tokenFoco
        for (atraso in longArrayOf(0L, 250L, 700L, 1400L)) {
            handler.postDelayed({
                if (meu == tokenFoco) {
                    diag.registrar("pedido de foco (${atraso} ms)")
                    alvo.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
                }
            }, atraso)
        }
    }

    // ---------- diagnóstico ----------

    private fun alternarDiagnostico() {
        diag.ativo = !diag.ativo
        if (diag.ativo) diag.limpar()
        diag.registrar("registro ligado")
        definir(btnDiag, "Registrar o foco do TalkBack: ${if (diag.ativo) "ligado" else "desligado"}")
        visivel(btnCompartilhar, diag.temRegistros)
    }

    private fun compartilharRelatorio() {
        val envio = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Relatório do foco do TalkBack")
            putExtra(Intent.EXTRA_TEXT, diag.relatorio(this@MainActivity))
        }
        startActivity(Intent.createChooser(envio, "Compartilhar relatório"))
    }

    // ---------- apoio ----------

    private fun definir(visao: TextView, novo: String) {
        if (visao.text.toString() != novo) visao.text = novo
    }

    private fun visivel(visao: View, mostrar: Boolean) {
        val alvo = if (mostrar) View.VISIBLE else View.GONE
        if (visao.visibility != alvo) visao.visibility = alvo
    }

    private fun plural(n: Int, singular: String, plural: String): String =
        "$n ${if (n == 1) singular else plural}"

    private fun descreverJogos(jogos: List<List<Carta>>): String =
        if (jogos.isEmpty()) "nenhum"
        else jogos.joinToString("; ") { jogo -> jogo.joinToString(", ") { it.nomeFalado } }

    private fun rotuloDoValor(valor: Int): String =
        when (valor) {
            1 -> "A"
            11 -> "J"
            12 -> "Q"
            13 -> "K"
            else -> valor.toString()
        }

    private fun simboloDoNaipe(naipe: Naipe): String =
        when (naipe) {
            Naipe.PAUS -> "♣"
            Naipe.OUROS -> "♦"
            Naipe.COPAS -> "♥"
            Naipe.ESPADAS -> "♠"
        }

    private fun dp(valor: Int): Int =
        (valor * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        private val COR_FUNDO = Color.parseColor("#121212")
        private val COR_TEXTO = Color.parseColor("#FFFFFF")
        private val COR_TITULO = Color.parseColor("#FFD54F")
        private val COR_BOTAO = Color.parseColor("#3949AB")
        private val COR_SELECAO = Color.parseColor("#FFD54F")
        private val COR_BORDA = Color.parseColor("#616161")
        private val COR_CORINGA = Color.parseColor("#E65100")
        private val COR_VERMELHO = Color.parseColor("#B00020")
    }
}
