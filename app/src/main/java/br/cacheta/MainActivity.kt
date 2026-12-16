package br.cacheta

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import br.cacheta.regras.Acao
import br.cacheta.regras.Carta
import br.cacheta.regras.Computador
import br.cacheta.regras.Entrega
import br.cacheta.regras.Fase
import br.cacheta.regras.MesaDeJogo
import br.cacheta.regras.Naipe
import br.cacheta.regras.Partida
import br.cacheta.regras.Regras
import br.cacheta.regras.VisaoDoJogo
import br.cacheta.rede.Protocolo
import br.cacheta.rede.Online
import br.cacheta.rede.SalaBluetooth
import br.cacheta.rede.SalaDeJogo
import br.cacheta.rede.Amigos
import br.cacheta.rede.Convites
import br.cacheta.rede.SalaOnline
import kotlin.random.Random

/**
 * Tela do jogo: contra o computador ou com amigos pelo Bluetooth (de 2 a 4 pessoas).
 *
 * A tela só desenha uma [VisaoDoJogo]: o que o jogador pode ver da partida. Contra o computador e no
 * celular de quem criou a sala, a visão vem da [MesaDeJogo]; nos outros celulares, vem pelo Bluetooth.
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
    private lateinit var sons: Sons

    private enum class Modo { LOCAL, ANFITRIAO, CONVIDADO }

    private var modo = Modo.LOCAL
    private var mesa: MesaDeJogo? = null // só contra o computador e no anfitrião
    private var visao: VisaoDoJogo? = null
    private var proximoInicio = 0
    private var ocupado = false
    private var falasPendentes = 0
    private var aguardando = false // amigo: esperando o anfitrião responder a uma jogada
    private var comCoringa = true
    private var tokenFoco = 0

    private val selecionadas = LinkedHashSet<Carta>()
    private val botoesDeCarta = HashMap<Carta, Button>()

    private lateinit var tvStatus: TextView
    private lateinit var tvCoringa: TextView
    private lateinit var tvMesa: TextView
    private lateinit var mesaVisual: LinearLayout
    private lateinit var cartaBolo: TextView
    private lateinit var cartaDescarte: TextView
    private lateinit var cartaDoCoringa: TextView
    private lateinit var espacoDoCoringa: View
    private lateinit var tvAdversarios: List<TextView>
    private lateinit var tvMeusJogos: TextView
    private lateinit var tvTituloMao: TextView
    private lateinit var gridMao: GridLayout
    private lateinit var lequeMao: LinearLayout
    private lateinit var rolagemLeque: HorizontalScrollView
    private lateinit var btnLeque: Button
    private lateinit var btnSons: Button
    private lateinit var btnVoz: Button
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

    // Bluetooth
    private lateinit var telaBluetooth: LinearLayout
    private lateinit var tvTituloBt: TextView
    private lateinit var etNome: EditText
    private lateinit var tvBtStatus: TextView
    private lateinit var btnCriar: Button
    private lateinit var btnBuscar: Button
    private lateinit var etCodigo: EditText
    private lateinit var btnEntrarOnline: Button
    private lateinit var areaBusca: LinearLayout
    private lateinit var listaDeAparelhos: LinearLayout
    private lateinit var tvSala: TextView
    private lateinit var tvMensagem: TextView
    private lateinit var btnTeste: Button
    private lateinit var btnSairBt: Button
    private lateinit var btnModo: Button
    private lateinit var btnComecar: Button
    private lateinit var btnDiagBt: Button
    private lateinit var btnCompartilharBt: Button
    private var sala: SalaDeJogo? = null

    // amigos e convites (jogo online)
    private lateinit var amigos: Amigos
    private var convites: Convites? = null
    private var conviteAberto = false
    private lateinit var areaCadastroAmigos: LinearLayout
    private lateinit var tvMeuCodigo: TextView
    private lateinit var etCodigoAmigo: EditText
    private lateinit var etApelidoAmigo: EditText
    private lateinit var listaDeAmigos: LinearLayout
    private var online = false
    private var codigoDaSala = ""
    private var conectando = false
    private var contadorDeTeste = 0
    private var acaoPendente: (() -> Unit)? = null
    private var receptor: BroadcastReceiver? = null
    private val botoesDeAparelho = HashMap<String, Button>()

    // ---------- ciclo de vida ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefsDoJogo = getSharedPreferences("cacheta", MODE_PRIVATE)
        amigos = Amigos({ prefsDoJogo.getString("amigos", "") ?: "" }, { prefsDoJogo.edit().putString("amigos", it).apply() })
        voz = Voz(this, diag, getSharedPreferences("cacheta", MODE_PRIVATE).getString("motor", null))
        sons = Sons(this)
        sons.ligados = getSharedPreferences("cacheta", MODE_PRIVATE).getBoolean("sons", true)
        setContentView(montarTela())
        mostrarMenu()
    }

    override fun onPause() {
        (sala as? SalaOnline)?.definirSegundoPlano(true)
        convites?.parar()
        convites = null
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        (sala as? SalaOnline)?.definirSegundoPlano(false)
        if (convites == null) {
            convites = Convites(Online.URL_DO_BANCO, meuCodigoDeAmigo(), ::aoReceberConvite) { diag.registrar(it) }
                .also { it.iniciar() }
        }
    }

    override fun onDestroy() {
        pararBluetooth()
        handler.removeCallbacksAndMessages(null)
        voz.encerrar()
        sons.encerrar()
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
            .setPositiveButton("Sim") { _, _ ->
                pararBluetooth()
                mostrarMenu()
            }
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

    private fun cartaDesenhada(): TextView =
        TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.DEFAULT_BOLD
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    /** Desenha uma carta de frente (ou o lugar vazio) no espaço da mesa. */
    private fun pintarCarta(vista: TextView, carta: Carta?, destaque: Boolean = false) {
        if (carta == null) {
            definir(vista, "vazio")
            vista.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            vista.setTextColor(COR_TEXTO)
            vista.background = fundo(Color.TRANSPARENT, COR_BORDA, 2)
            return
        }
        vista.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
        definir(vista, "${rotuloDoValor(carta.valor)}\n${simboloDoNaipe(carta.naipe)}")
        val vermelho = carta.naipe == Naipe.OUROS || carta.naipe == Naipe.COPAS
        vista.setTextColor(if (vermelho) COR_VERMELHO else Color.BLACK)
        vista.background = fundo(Color.WHITE, if (destaque) COR_CORINGA else COR_BORDA, if (destaque) 4 else 2)
    }

    private fun pintarBolo(vista: TextView, quantidade: Int) {
        vista.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        definir(vista, quantidade.toString())
        vista.setTextColor(Color.WHITE)
        vista.background = fundo(COR_BOTAO, Color.WHITE, 3)
    }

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

        // Para quem enxerga: o bolo, o descarte e o coringa desenhados como cartas.
        // O leitor de tela ignora, porque já lê o texto da mesa.
        cartaBolo = cartaDesenhada()
        cartaDescarte = cartaDesenhada()
        cartaDoCoringa = cartaDesenhada()
        fun espaco(legenda: String, carta: TextView): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(texto(14f).apply { text = legenda; gravity = Gravity.CENTER })
                addView(carta, LinearLayout.LayoutParams(dp(72), dp(104)))
            }
        espacoDoCoringa = espaco("Coringa", cartaDoCoringa)
        mesaVisual = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            val margens = LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(10), 0, dp(10), 0) }
            addView(espaco("Bolo", cartaBolo), margens)
            addView(espaco("Descarte", cartaDescarte), margens)
            addView(espacoDoCoringa, margens)
            visibility = View.GONE
        }
        tvAdversarios = List(3) { texto() }
        tvMeusJogos = texto()
        tvTituloMao = texto(20f, negrito = true, titulo = true).apply { text = "Suas cartas" }

        gridMao = GridLayout(this).apply { columnCount = 5 }
        lequeMao = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(36), dp(34), dp(36), dp(10))
        }
        rolagemLeque = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipChildren = false
            clipToPadding = false
            addView(lequeMao)
        }

        btnComprar = botaoAcao("Comprar do bolo") { comprarDoBolo() }
        btnPegar = botaoAcao("Pegar descarte") { pegarDescarte() }
        btnBaixar = botaoAcao("Baixar jogo com as cartas selecionadas") { baixarJogo() }
        btnDescartar = botaoAcao("Descartar a carta selecionada") { descartar() }
        btnNova = botaoAcao("Nova partida") { aoTocarNova() }
        btnDiag = botaoAcao("Registrar o foco do TalkBack: desligado") { alternarDiagnostico() }
        btnCompartilhar = botaoAcao("Compartilhar relatório do foco") { compartilharRelatorio() }

        btnMenu = botaoAcao("Trocar de jogo") { if (modo == Modo.LOCAL) mostrarMenu() else voltarParaSala() }
        tvTituloMenu = texto(24f, negrito = true, titulo = true).apply { text = "Blind Game Collection. Escolha o jogo" }
        val btnCacheta = botaoAcao("Jogar cacheta, com coringa") { iniciarJogo(true) }
        val btnPife = botaoAcao("Jogar pife, sem coringa") { iniciarJogo(false) }

        val btnBluetooth = botaoAcao("Jogar pelo Bluetooth, com amigos") { abrirBluetooth() }
        val btnOnline = botaoAcao("Jogar online, com um código") { abrirOnline() }
        val btnPaciencia = botaoAcao("Paciência, jogar sozinho") { startActivity(Intent(this, PacienciaActivity::class.java)) }
        val btnTetris = botaoAcao("Tetris, com sons") { startActivity(Intent(this, TetrisActivity::class.java)) }
        btnLeque = botaoAcao(rotuloDoLeque()) { alternarLeque() }
        btnSons = botaoAcao(rotuloDosSons()) { alternarSons() }
        btnVoz = botaoAcao(rotuloDaVoz()) { alternarVoz() }
        val btnAtualizar = botaoAcao("Verificar atualização") { verificarAtualizacao() }
        val tvVersao = texto().apply { text = "Versão instalada: ${versaoInstalada().second}" }

        menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tvTituloMenu)
            addView(btnCacheta)
            addView(btnPife)
            addView(btnBluetooth)
            addView(btnOnline)
            addView(btnPaciencia)
            addView(btnTetris)
            addView(btnLeque)
            addView(btnSons)
            addView(btnVoz)
            addView(btnAtualizar)
            addView(tvVersao)
        }

        telaBluetooth = montarTelaBluetooth()
        telaBluetooth.visibility = View.GONE

        telaDeJogo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (item in listOf(tvStatus, tvCoringa, tvMesa, mesaVisual) + tvAdversarios + listOf(tvMeusJogos, tvTituloMao, gridMao, rolagemLeque)) {
            telaDeJogo.addView(item, LinearLayout.LayoutParams(MATCH, WRAP))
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
        conteudo.addView(telaBluetooth, LinearLayout.LayoutParams(MATCH, WRAP))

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
        modo = Modo.LOCAL
        mesa = null
        visao = null
        aguardando = false
        visivel(telaDeJogo, false)
        visivel(telaBluetooth, false)
        visivel(menu, true)
        focar(tvTituloMenu)
    }

    private fun iniciarJogo(cacheta: Boolean) {
        comCoringa = cacheta
        proximoInicio = 0
        novaPartida()
    }

    // ---------- aparência da mão ----------

    /** 0 = automático (leque só sem leitor de tela), 1 = sempre leque, 2 = sempre grade. */
    private var preferenciaDeLeque: Int
        get() = getSharedPreferences("cacheta", MODE_PRIVATE).getInt("leque", 0)
        set(valor) = getSharedPreferences("cacheta", MODE_PRIVATE).edit().putInt("leque", valor).apply()

    private fun usarLeque(): Boolean =
        when (preferenciaDeLeque) {
            1 -> true
            2 -> false
            else -> !voz.leitorDeTelaLigado()
        }

    private fun rotuloDoLeque(): String =
        "Cartas em leque: " + when (preferenciaDeLeque) {
            1 -> "sempre"
            2 -> "nunca"
            else -> "automático, só sem leitor de tela"
        }

    private fun alternarLeque() {
        preferenciaDeLeque = (preferenciaDeLeque + 1) % 3
        definir(btnLeque, rotuloDoLeque())
        voz.falar(rotuloDoLeque())
    }

    private fun rotuloDaVoz(): String = "Voz do jogo: " + voz.rotuloDoMotor(voz.pacoteDoMotor) + ". Toque para trocar."

    /** Passa pelas vozes instaladas, uma a cada toque: padrão do sistema, Google, Eloquence... */
    private fun alternarVoz() {
        val opcoes = listOf<String?>(null) + voz.motores().map { it.name }
        val proxima = opcoes[(opcoes.indexOf(voz.pacoteDoMotor) + 1) % opcoes.size]
        voz.trocarMotor(proxima)
        getSharedPreferences("cacheta", MODE_PRIVATE).edit().apply {
            if (proxima == null) remove("motor") else putString("motor", proxima)
        }.apply()
        // O motor novo demora um instante para abrir; a fala entra na fila e sai quando ele estiver pronto.
        definir(btnVoz, rotuloDaVoz())
        voz.falar("Voz do jogo: " + voz.rotuloDoMotor(proxima) + ". É assim que o jogo vai narrar.")
    }

    private fun rotuloDosSons(): String = "Sons do jogo: " + if (sons.ligados) "ligados" else "desligados"

    private fun alternarSons() {
        sons.ligados = !sons.ligados
        getSharedPreferences("cacheta", MODE_PRIVATE).edit().putBoolean("sons", sons.ligados).apply()
        definir(btnSons, rotuloDosSons())
        voz.falar(rotuloDosSons())
        sons.tocar("descartar")
    }

    // ---------- atualização ----------

    /** Número e nome da versão instalada. */
    @Suppress("DEPRECATION")
    private fun versaoInstalada(): Pair<Int, String> =
        try {
            val info = packageManager.getPackageInfo(packageName, 0)
            Pair(info.versionCode, info.versionName ?: "")
        } catch (e: Exception) {
            Pair(0, "desconhecida")
        }

    private fun verificarAtualizacao() {
        voz.falar("Procurando atualização.")
        Atualizador.verificar(versaoInstalada().first) { resultado ->
            when (resultado) {
                is Atualizador.Resultado.EmDia -> voz.falar("Você já está com a versão mais nova.")
                is Atualizador.Resultado.Falha -> voz.falar(resultado.motivo)
                is Atualizador.Resultado.Nova -> {
                    voz.falar("Há uma versão nova, a número ${resultado.numero}.")
                    AlertDialog.Builder(this)
                        .setMessage("Há uma versão nova, a número ${resultado.numero}. Deseja atualizar agora?")
                        .setPositiveButton("Atualizar") { _, _ ->
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(resultado.link)))
                                voz.falar(
                                    "Baixando. Quando terminar, abra o arquivo baixado e toque em instalar."
                                )
                            } catch (e: Exception) {
                                voz.falar("Não consegui abrir o endereço da atualização.")
                            }
                        }
                        .setNegativeButton("Agora não", null)
                        .show()
                }
            }
        }
    }

    // ---------- Bluetooth ----------

    private fun montarTelaBluetooth(): LinearLayout {
        tvTituloBt = texto(24f, negrito = true, titulo = true).apply { text = "Jogar pelo Bluetooth" }

        etNome = EditText(this).apply {
            hint = "Seu nome"
            setHintTextColor(Color.parseColor("#BDBDBD"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_DONE
            maxLines = 1
            filters = arrayOf(InputFilter.LengthFilter(20))
            minimumHeight = dp(56)
            setText(getSharedPreferences("cacheta", MODE_PRIVATE).getString("nome", "") ?: "")
        }

        tvBtStatus = texto()
        btnCriar = botaoAcao("Criar partida") { if (online) criarSalaOnline() else criarSala() }
        etCodigo = EditText(this).apply {
            hint = "Código da sala"
            setHintTextColor(Color.parseColor("#BDBDBD"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            imeOptions = EditorInfo.IME_ACTION_DONE
            maxLines = 1
            filters = arrayOf(InputFilter.LengthFilter(5))
            minimumHeight = dp(56)
        }
        btnEntrarOnline = botaoAcao("Entrar na sala") { entrarOnline() }

        // Amigos: código próprio para passar, cadastro de amigos e, na sala, o botão de chamar.
        val tvTituloAmigos = texto(20f, negrito = true, titulo = true).apply { text = "Amigos" }
        tvMeuCodigo = texto()
        atualizarTextoDoMeuCodigo()
        val btnCompartilharCodigo = botaoAcao("Compartilhar meu código de amigo") { compartilharMeuCodigo() }
        etCodigoAmigo = EditText(this).apply {
            hint = "Código do amigo"
            setHintTextColor(Color.parseColor("#BDBDBD"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            imeOptions = EditorInfo.IME_ACTION_NEXT
            maxLines = 1
            filters = arrayOf(InputFilter.LengthFilter(Amigos.TAMANHO_DO_CODIGO))
            minimumHeight = dp(56)
        }
        etApelidoAmigo = EditText(this).apply {
            hint = "Nome do amigo"
            setHintTextColor(Color.parseColor("#BDBDBD"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_DONE
            maxLines = 1
            filters = arrayOf(InputFilter.LengthFilter(20))
            minimumHeight = dp(56)
        }
        val btnAdicionarAmigo = botaoAcao("Adicionar amigo") { adicionarAmigo() }
        areaCadastroAmigos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tvTituloAmigos)
            addView(tvMeuCodigo)
            addView(btnCompartilharCodigo)
            addView(etCodigoAmigo, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(etApelidoAmigo, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(btnAdicionarAmigo)
        }
        listaDeAmigos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        btnBuscar = botaoAcao("Buscar amigo") { buscarAmigo() }

        val tvTituloLista = texto(20f, negrito = true, titulo = true).apply { text = "Aparelhos encontrados" }
        listaDeAparelhos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        areaBusca = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tvTituloLista)
            addView(listaDeAparelhos)
        }

        tvSala = texto(20f, negrito = true)
        tvMensagem = texto()
        btnTeste = botaoAcao("Enviar mensagem de teste") { enviarTeste() }
        btnModo = botaoAcao("") { alternarJogoDaSala() }
        btnComecar = botaoAcao("Começar jogo") { comecarJogoEmRede() }
        btnSairBt = botaoAcao("Cancelar e voltar ao início") {
            pararBluetooth()
            estadoInicialBt()
            dizer("Conexão encerrada.")
        }

        btnDiagBt = botaoAcao("Registrar o foco do TalkBack: desligado") { alternarDiagnostico() }
        btnCompartilharBt = botaoAcao("Compartilhar relatório do foco") { compartilharRelatorio() }
        btnCompartilharBt.visibility = View.GONE

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tvTituloBt)
            addView(etNome, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(tvBtStatus)
            addView(btnCriar)
            addView(btnBuscar)
            addView(etCodigo, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(btnEntrarOnline)
            addView(areaCadastroAmigos)
            addView(listaDeAmigos)
            addView(areaBusca)
            addView(tvSala)
            addView(tvMensagem)
            addView(btnModo)
            addView(btnComecar)
            addView(btnTeste)
            addView(btnSairBt)
            addView(btnDiagBt)
            addView(btnCompartilharBt)
        }
    }

    private fun abrirOnline() {
        online = true
        tvTituloBt.text = "Jogar online"
        abrirTelaDaSala()
    }

    private fun abrirBluetooth() {
        online = false
        tvTituloBt.text = "Jogar pelo Bluetooth"
        abrirTelaDaSala()
    }

    private fun abrirTelaDaSala() {
        pararBluetooth()
        visivel(menu, false)
        visivel(telaDeJogo, false)
        visivel(telaBluetooth, true)
        estadoInicialBt()
        focar(tvTituloBt)
    }

    private fun estadoInicialBt() {
        visivel(etNome, true)
        visivel(btnCriar, true)
        visivel(btnBuscar, !online)
        visivel(etCodigo, online)
        visivel(btnEntrarOnline, online)
        visivel(areaCadastroAmigos, online)
        visivel(listaDeAmigos, online)
        atualizarListaDeAmigos()
        visivel(areaBusca, false)
        visivel(tvSala, false)
        visivel(tvMensagem, false)
        visivel(btnTeste, false)
        visivel(btnSairBt, false)
        visivel(btnModo, false)
        visivel(btnComecar, false)
        definir(btnCriar, if (online) "Criar sala" else "Criar partida")
        definir(
            tvBtStatus,
            if (online) {
                "Digite seu nome. Quem cria a sala recebe um código para passar aos amigos, e eles digitam o código para entrar."
            } else {
                "Digite seu nome. Um dos celulares cria a partida e os outros procuram o amigo."
            }
        )
    }

    private fun estadoBusca() {
        visivel(etNome, false)
        visivel(btnCriar, false)
        visivel(btnBuscar, false)
        visivel(etCodigo, false)
        visivel(btnEntrarOnline, false)
        visivel(areaCadastroAmigos, false)
        visivel(listaDeAmigos, false)
        visivel(areaBusca, true)
        visivel(tvSala, false)
        visivel(tvMensagem, false)
        visivel(btnTeste, false)
        visivel(btnSairBt, true)
        visivel(btnModo, false)
        visivel(btnComecar, false)
    }

    private fun estadoSala() {
        visivel(etNome, false)
        visivel(btnCriar, false)
        visivel(btnBuscar, false)
        visivel(etCodigo, false)
        visivel(btnEntrarOnline, false)
        visivel(areaBusca, false)
        visivel(tvSala, true)
        visivel(tvMensagem, true)
        visivel(btnTeste, true)
        visivel(btnSairBt, true)
        val anfitriao = sala?.souAnfitriao == true
        visivel(areaCadastroAmigos, false)
        visivel(listaDeAmigos, online && anfitriao)
        atualizarListaDeAmigos()
        visivel(btnModo, anfitriao)
        visivel(btnComecar, anfitriao)
        definir(btnModo, rotuloDoModo())
    }

    // ---------- amigos e convites ----------

    private fun meuCodigoDeAmigo(): String {
        val prefs = getSharedPreferences("cacheta", MODE_PRIVATE)
        val atual = prefs.getString("codigo_de_amigo", null)
        if (!atual.isNullOrEmpty()) return atual
        val novo = Amigos.gerarCodigo()
        prefs.edit().putString("codigo_de_amigo", novo).apply()
        return novo
    }

    private fun atualizarTextoDoMeuCodigo() {
        val codigo = meuCodigoDeAmigo()
        tvMeuCodigo.text = "Seu código de amigo: $codigo. Passe para um amigo adicionar você, ou adicione o código dele abaixo."
        tvMeuCodigo.contentDescription =
            "Seu código de amigo: ${codigo.toList().joinToString(", ")}. Passe para um amigo adicionar você, ou adicione o código dele abaixo."
    }

    private fun compartilharMeuCodigo() {
        val envio = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Meu código de amigo no Blind Game Collection: ${meuCodigoDeAmigo()}. Adicione para eu poder chamar você para jogar.")
        }
        startActivity(Intent.createChooser(envio, "Compartilhar meu código"))
    }

    private fun adicionarAmigo() {
        val nome = Protocolo.limparNome(etApelidoAmigo.text.toString())
        val erro = amigos.adicionar(etCodigoAmigo.text.toString(), etApelidoAmigo.text.toString(), meuCodigoDeAmigo())
        if (erro != null) {
            dizer(erro)
            return
        }
        etCodigoAmigo.setText("")
        etApelidoAmigo.setText("")
        atualizarListaDeAmigos()
        dizer("Amigo adicionado: $nome.")
    }

    /** Na sala (como anfitrião) cada amigo tem um botão de chamar; fora dela, um de remover. */
    private fun atualizarListaDeAmigos() {
        listaDeAmigos.removeAllViews()
        val chamando = sala?.souAnfitriao == true
        for (a in amigos.lista()) {
            val botao = if (chamando) {
                botaoAcao("Chamar ${a.nome} para jogar") { chamarAmigo(a) }
            } else {
                botaoAcao("Remover o amigo ${a.nome}") { removerAmigo(a) }
            }
            listaDeAmigos.addView(botao)
        }
    }

    private fun removerAmigo(a: Amigos.Amigo) {
        amigos.remover(a.codigo)
        atualizarListaDeAmigos()
        dizer("Amigo removido: ${a.nome}.")
    }

    private fun chamarAmigo(a: Amigos.Amigo) {
        val sala = codigoDaSala
        if (sala.isEmpty()) {
            dizer("A sala ainda não foi criada.")
            return
        }
        dizer("Enviando o convite para ${a.nome}.")
        Convites.enviar(Online.URL_DO_BANCO, a.codigo, nomeEscolhido(), meuCodigoDeAmigo(), sala) { ok ->
            dizer(
                if (ok) "Convite enviado para ${a.nome}. Ele precisa estar com o jogo aberto para receber."
                else "Não consegui enviar o convite. Confira a internet."
            )
        }
    }

    private fun aoReceberConvite(nome: String, codigoDoAmigo: String, salaConvidada: String) {
        if (conviteAberto) return
        if (telaDeJogo.visibility == View.VISIBLE || sala != null || conectando) {
            val texto = "$nome chamou você para jogar. Termine o que está fazendo e peça para ele chamar de novo."
            voz.falar(texto)
            Toast.makeText(this, texto, Toast.LENGTH_LONG).show()
            return
        }
        conviteAberto = true
        voz.falar("$nome chamou você para jogar. Quer entrar na sala?")
        AlertDialog.Builder(this)
            .setTitle("$nome chamou você para jogar")
            .setMessage("Entrar na sala dele agora?")
            .setPositiveButton("Entrar") { _, _ ->
                conviteAberto = false
                aceitarConvite(nome, codigoDoAmigo, salaConvidada)
            }
            .setNegativeButton("Agora não") { _, _ -> conviteAberto = false }
            .setOnCancelListener { conviteAberto = false }
            .show()
    }

    private fun aceitarConvite(nome: String, codigoDoAmigo: String, salaConvidada: String) {
        amigos.adicionar(codigoDoAmigo, nome, meuCodigoDeAmigo()) // quem me chamou vira meu amigo
        if (!(online && telaBluetooth.visibility == View.VISIBLE)) abrirOnline()
        etCodigo.setText(salaConvidada)
        if (etNome.text.toString().trim().isEmpty()) {
            dizer("Digite o seu nome e toque em entrar na sala.")
            focar(etNome)
        } else {
            entrarOnline()
        }
    }

    private fun rotuloDoModo(): String =
        "Jogo: " + (if (comCoringa) "cacheta, com coringa" else "pife, sem coringa") + ". Toque para trocar."

    private fun mostrarTelaBt() {
        visivel(menu, false)
        visivel(telaDeJogo, false)
        visivel(telaBluetooth, true)
    }

    /** Mostra e fala o aviso. */
    private fun dizer(texto: String) {
        diag.registrar("bluetooth: $texto")
        definir(tvBtStatus, texto)
        visivel(btnCompartilharBt, diag.temRegistros)
        voz.falar(texto)
    }

    private fun nomeEscolhido(): String {
        val digitado = etNome.text.toString().trim()
        getSharedPreferences("cacheta", MODE_PRIVATE).edit().putString("nome", digitado).apply()
        return if (digitado.isEmpty()) "Jogador" else digitado
    }

    private fun adaptador(): BluetoothAdapter? = getSystemService(BluetoothManager::class.java)?.adapter

    private fun adaptadorPronto(): BluetoothAdapter? {
        val a = adaptador()
        if (a == null) {
            dizer("Este aparelho não tem Bluetooth.")
            return null
        }
        if (!a.isEnabled) {
            dizer("O Bluetooth está desligado. Ligue o Bluetooth do celular e tente de novo.")
            return null
        }
        return a
    }

    private fun permissoesDoBluetooth(): List<String> =
        if (Build.VERSION.SDK_INT >= 31) {
            listOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun pedirPermissoes(depois: () -> Unit) {
        val faltam = permissoesDoBluetooth().filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (faltam.isEmpty()) {
            depois()
            return
        }
        acaoPendente = depois
        requestPermissions(faltam.toTypedArray(), REQ_PERMISSOES)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_PERMISSOES) return
        val acao = acaoPendente
        acaoPendente = null
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            acao?.invoke()
        } else {
            dizer(
                "Sem a permissão do Bluetooth não dá para jogar com amigos. " +
                    "Você pode liberar nas configurações do aplicativo."
            )
        }
    }

    private fun criarSala() {
        val a = adaptadorPronto() ?: return
        pedirPermissoes {
            pararBluetooth()
            val nova = SalaBluetooth(a, nomeEscolhido(), ouvinteDaSala) { diag.registrar("bluetooth: $it") }
            sala = nova
            if (!nova.criar()) {
                sala = null
                return@pedirPermissoes
            }
            estadoSala()
            definir(tvMensagem, "Ainda não há mensagens.")
            diag.registrar("ação: sala criada")
            // O Android pergunta se o aparelho pode ficar visível; o aviso falado vem depois da resposta.
            try {
                val pedido = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                    .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                startActivityForResult(pedido, REQ_VISIVEL)
            } catch (e: Exception) {
                avisarSalaCriada(visivel = false)
            }
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VISIVEL) {
            avisarSalaCriada(visivel = resultCode != RESULT_CANCELED)
        }
    }

    private fun avisarSalaCriada(visivel: Boolean) {
        val a = adaptador()
        val aparelho = try {
            a?.name
        } catch (e: SecurityException) {
            null
        } ?: "o seu aparelho"
        val parte = if (visivel) {
            "Seu aparelho ficou visível por 5 minutos."
        } else {
            "Seu aparelho não ficou visível, então seu amigo só vai achá-lo se vocês já tiverem pareado os aparelhos."
        }
        dizer(
            "Sala criada. $parte Peça aos seus amigos para tocarem em buscar amigo e escolher $aparelho. " +
                "Quando todos entrarem, escolha o jogo e toque em começar jogo."
        )
        focar(tvSala)
    }

    private fun criarSalaOnline() {
        val nova = SalaOnline(Online.URL_DO_BANCO, nomeEscolhido(), ouvinteDaSala) { diag.registrar("online: $it") }
        pararBluetooth()
        sala = nova
        codigoDaSala = ""
        diag.registrar("ação: criar sala online")
        dizer("Criando a sala. Aguarde.")
        nova.criar()
    }

    private fun entrarOnline() {
        if (conectando) return
        val digitado = etCodigo.text.toString().trim()
        if (digitado.isEmpty()) {
            dizer("Digite o código da sala que seu amigo passou.")
            focar(etCodigo)
            return
        }
        pararBluetooth()
        val nova = SalaOnline(Online.URL_DO_BANCO, nomeEscolhido(), ouvinteDaSala) { diag.registrar("online: $it") }
        sala = nova
        conectando = true
        codigoDaSala = digitado.uppercase()
        diag.registrar("ação: entrar na sala online")
        dizer("Entrando na sala. Aguarde.")
        nova.entrarPorCodigo(digitado)
    }

    private fun buscarAmigo() {
        val a = adaptadorPronto() ?: return
        pedirPermissoes {
            pararBluetooth()
            estadoBusca()
            listarAparelhosPareados(a)
            registrarReceptor()
            val comecou = try {
                a.startDiscovery()
            } catch (e: SecurityException) {
                false
            }
            if (comecou) {
                dizer("Procurando aparelhos. Toque no aparelho do seu amigo quando ele aparecer.")
            } else {
                dizer("Não foi possível procurar aparelhos. Toque num aparelho já pareado, se aparecer na lista.")
            }
            focar(tvBtStatus)
        }
    }

    private fun listarAparelhosPareados(a: BluetoothAdapter) {
        try {
            for (aparelho in a.bondedDevices) mostrarAparelho(aparelho, null)
        } catch (e: SecurityException) {
            diag.registrar("sem permissão para listar aparelhos pareados")
        }
    }

    private fun registrarReceptor() {
        if (receptor != null) return
        val novo = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED -> {
                        val aparelho = aparelhoDaIntent(intent) ?: return
                        mostrarAparelho(aparelho, intent.getStringExtra(BluetoothDevice.EXTRA_NAME))
                    }

                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        val total = botoesDeAparelho.size
                        dizer(
                            "Busca terminada. " +
                                plural(total, "aparelho na lista", "aparelhos na lista") + "."
                        )
                    }
                }
            }
        }
        val filtro = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(novo, filtro, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(novo, filtro)
        }
        receptor = novo
    }

    @Suppress("DEPRECATION")
    private fun aparelhoDaIntent(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        }

    private fun nomeDoAparelho(aparelho: BluetoothDevice): String? =
        try {
            aparelho.name
        } catch (e: SecurityException) {
            null
        }

    /** Um botão fixo por aparelho: se o aparelho já está na lista, só o nome é atualizado. */
    private fun mostrarAparelho(aparelho: BluetoothDevice, nomeDaBusca: String?) {
        val endereco = aparelho.address ?: return
        val nome = nomeDoAparelho(aparelho) ?: nomeDaBusca
        val rotulo = nome ?: "Aparelho sem nome, final ${endereco.takeLast(5)}"
        val existente = botoesDeAparelho[endereco]
        if (existente != null) {
            definir(existente, rotulo)
            return
        }
        val botao = botaoAcao(rotulo) { conectarAo(aparelho) }
        botoesDeAparelho[endereco] = botao
        listaDeAparelhos.addView(botao)
    }

    private fun limparAparelhos() {
        botoesDeAparelho.clear()
        if (::listaDeAparelhos.isInitialized) listaDeAparelhos.removeAllViews()
    }

    private fun conectarAo(aparelho: BluetoothDevice) {
        if (conectando) return
        val a = adaptadorPronto() ?: return
        conectando = true
        pararBusca()
        val rotulo = botoesDeAparelho[aparelho.address]?.text?.toString() ?: "o aparelho"
        val nova = SalaBluetooth(a, nomeEscolhido(), ouvinteDaSala) { diag.registrar("bluetooth: $it") }
        sala?.encerrar()
        sala = nova
        dizer("Conectando a $rotulo. Aguarde.")
        nova.entrar(aparelho)
    }

    private fun pararBusca() {
        receptor?.let {
            try {
                unregisterReceiver(it)
            } catch (e: Exception) {
                // já estava desligado
            }
        }
        receptor = null
        try {
            adaptador()?.cancelDiscovery()
        } catch (e: SecurityException) {
            // sem permissão: nada para cancelar
        }
    }

    private fun pararBluetooth() {
        conectando = false
        pararBusca()
        sala?.encerrar()
        sala = null
        limparAparelhos()
    }

    private fun enviarTeste() {
        val atual = sala ?: return
        contadorDeTeste++
        val texto = "Olá, teste número $contadorDeTeste"
        atual.enviarMensagem(texto)
        definir(tvMensagem, "Você enviou: $texto")
        voz.falar("Mensagem enviada.")
    }

    private val ouvinteDaSala = object : SalaBluetooth.Ouvinte {
        override fun aoMudarJogadores(nomes: List<String>) {
            val codigo = if (online && codigoDaSala.isNotEmpty()) "Código da sala: $codigoDaSala. " else ""
            definir(tvSala, "${codigo}Jogadores na sala (${nomes.size}): ${nomes.joinToString(", ")}")
            verificarSaidas(nomes)
        }

        override fun aoCriarSalaOnline(codigo: String) {
            codigoDaSala = codigo
            estadoSala()
            definir(tvMensagem, "Ainda não há mensagens.")
            dizer(
                "Sala criada. O código é ${codigo.toList().joinToString(", ")}. " +
                    "Passe esse código para seus amigos. Quando todos entrarem, escolha o jogo e toque em começar jogo."
            )
            focar(tvSala)
        }

        override fun aoEntrarNaSala() {
            conectando = false
            estadoSala()
            definir(tvMensagem, "Ainda não há mensagens.")
            dizer("Conectado à sala. Aguarde o anfitrião começar o jogo.")
            focar(tvSala)
        }

        override fun aoReceberMensagem(de: String, texto: String) {
            definir(tvMensagem, "$de disse: $texto")
            voz.falar("Mensagem de $de: $texto")
        }

        override fun aoReceberAcao(de: String, tipo: String, argumentos: String) {
            if (modo != Modo.ANFITRIAO) return
            val atual = mesa ?: return
            val indice = atual.partida.jogadores.indexOfFirst { it.nome == de }
            val acao = Acao.decodificar(tipo, argumentos)
            if (indice < 0 || acao == null) return
            diag.registrar("jogada de $de: $tipo")
            distribuir(atual.executar(indice, acao), "JOGADA")
        }

        override fun aoReceberJogo(comando: String, fala: String, foco: String, visao: String) {
            val nova = VisaoDoJogo.decodificar(visao) ?: return
            if (comando == "INICIO") {
                modo = Modo.CONVIDADO
                mesa = null
                mostrarJogo()
                aplicarJogada(nova, fala, foco)
            } else if (modo == Modo.CONVIDADO) {
                aplicarJogada(nova, fala, foco)
            }
        }

        override fun aoAvisar(texto: String) {
            if (telaDeJogo.visibility == View.VISIBLE) {
                diag.registrar("bluetooth (durante o jogo): $texto")
                // durante a partida, fala e mostra na tela: quem enxerga também precisa saber
                voz.falar(texto)
                Toast.makeText(this@MainActivity, texto, Toast.LENGTH_LONG).show()
            } else {
                dizer(texto)
            }
        }

        override fun aoFalharAoConectar(texto: String) {
            conectando = false
            sala?.encerrar()
            sala = null
            dizer(texto)
        }

        override fun aoPerderASala(texto: String) {
            pararBluetooth()
            modo = Modo.LOCAL
            mesa = null
            visao = null
            aguardando = false
            mostrarTelaBt()
            estadoInicialBt()
            dizer(texto)
        }
    }

    // ---------- jogo em rede ----------

    private fun alternarJogoDaSala() {
        comCoringa = !comCoringa
        definir(btnModo, rotuloDoModo())
        voz.falar(if (comCoringa) "Cacheta, com coringa." else "Pife, sem coringa.")
    }

    private fun comecarJogoEmRede() {
        val atual = sala ?: return
        if (!atual.souAnfitriao) return
        if (atual.jogadores().size < 2) {
            dizer("Ainda não há amigos na sala. Espere pelo menos mais uma pessoa entrar.")
            return
        }
        iniciarPartidaEmRede()
    }

    /** Anfitrião: monta a partida com quem está na sala e manda a cada um a sua visão. */
    private fun iniciarPartidaEmRede() {
        val atual = sala ?: return
        val nomes = atual.jogadores()
        if (nomes.size < 2) return
        atual.fecharEntrada()
        val partida = Partida(nomes, proximoInicio % nomes.size, Random.Default, -1, comCoringa)
        proximoInicio = (proximoInicio + 1) % nomes.size
        val nova = MesaDeJogo(partida)
        mesa = nova
        modo = Modo.ANFITRIAO
        diag.registrar("ação: começar jogo em rede com ${nomes.size} jogadores")
        mostrarJogo()
        distribuir(nova.inicio(), "INICIO")
    }

    /** Anfitrião: aplica a sua própria entrega e manda a dos outros pelo Bluetooth. */
    private fun distribuir(entregas: Map<Int, Entrega>, comando: String) {
        val atual = mesa ?: return
        for ((indice, entrega) in entregas) {
            if (indice == 0) {
                aplicarJogada(entrega.visao, entrega.fala, entrega.foco)
            } else {
                val nome = atual.partida.jogadores[indice].nome
                sala?.enviarPara(nome, Protocolo.jogada(comando, entrega.fala, entrega.foco, entrega.visao.codificar()))
            }
        }
    }

    /** Anfitrião: se alguém saiu no meio da partida, ela termina sem vencedor. */
    private fun verificarSaidas(nomes: List<String>) {
        if (modo != Modo.ANFITRIAO) return
        val atual = mesa ?: return
        if (atual.partida.terminada) return
        val sairam = atual.partida.jogadores.map { it.nome }.filter { it !in nomes }
        if (sairam.isEmpty()) return
        distribuir(
            atual.encerrarComEmpate("${sairam.joinToString(" e ")} saiu da sala. A partida terminou sem vencedor."),
            "JOGADA"
        )
    }

    private fun voltarParaSala() {
        val atual = sala
        if (atual == null) {
            mostrarMenu()
            return
        }
        val anfitriao = atual.souAnfitriao
        if (anfitriao) atual.abrirEntrada()
        modo = Modo.LOCAL
        mesa = null
        visao = null
        aguardando = false
        mostrarTelaBt()
        estadoSala()
        dizer(
            if (anfitriao) {
                "De volta à sala. Escolha o jogo e toque em começar jogo quando todos estiverem prontos."
            } else {
                "De volta à sala. Aguarde o anfitrião começar outra partida."
            }
        )
        focar(tvSala)
    }

    private fun aoTocarNova() {
        if (modo == Modo.ANFITRIAO) iniciarPartidaEmRede() else novaPartida()
    }

    /** Mostra a tela do jogo com a mesa vazia, pronta para receber uma partida nova. */
    private fun mostrarJogo() {
        visivel(menu, false)
        visivel(telaBluetooth, false)
        visivel(telaDeJogo, true)
        selecionadas.clear()
        botoesDeCarta.clear()
        gridMao.removeAllViews()
        lequeMao.removeAllViews()
        aguardando = false
    }

    // ---------- partida ----------

    private fun novaPartida() {
        val partida = Partida(listOf("Você", "Computador"), proximoInicio, Random.Default, -1, comCoringa)
        proximoInicio = 1 - proximoInicio
        val nova = MesaDeJogo(partida)
        mesa = nova
        modo = Modo.LOCAL
        mostrarJogo()
        diag.registrar("ação: nova partida")

        var fala = nova.abertura()
        if (partida.jogadorDaVez != 0) fala += " " + jogarComputador().joinToString(" ")
        visao = partida.visaoPara(0)
        sons.tocar("embaralhar")
        atualizar()
        fala += fraseDaVez()
        anunciar(fala) { focar(if (fimDeJogo()) tvStatus else tvTituloMao) }
    }

    private fun bloqueado(): Boolean = ocupado || aguardando

    private fun comprarDoBolo() {
        val v = visao ?: return
        if (bloqueado() || !v.suaVez || v.fase != Fase.COMPRAR) return
        diag.registrar("ação: comprar do bolo")
        fazer(Acao.Comprar)
    }

    private fun pegarDescarte() {
        val v = visao ?: return
        if (bloqueado() || !v.suaVez || v.fase != Fase.COMPRAR) return
        diag.registrar("ação: pegar descarte")
        fazer(Acao.Pegar)
    }

    private fun baixarJogo() {
        val v = visao ?: return
        if (bloqueado() || !v.suaVez || v.fase != Fase.JOGAR) return
        diag.registrar("ação: baixar jogo")
        val cartas = v.minhaMao.filter { it in selecionadas }
        if (cartas.size < Regras.MINIMO_DO_JOGO) {
            anunciar("Selecione pelo menos três cartas para formar um jogo.") {}
            return
        }
        fazer(Acao.Baixar(cartas))
    }

    private fun descartar() {
        val v = visao ?: return
        if (bloqueado() || !v.suaVez || v.fase != Fase.JOGAR) return
        diag.registrar("ação: descartar")
        val escolhidas = v.minhaMao.filter { it in selecionadas }
        if (escolhidas.size != 1) {
            anunciar("Selecione uma única carta para descartar.") {}
            return
        }
        fazer(Acao.Descartar(escolhidas[0]))
    }

    /** Executa a ação aqui (contra o computador ou no anfitrião) ou pede ao anfitrião (amigo). */
    private fun fazer(acao: Acao) {
        val atual = mesa
        when (modo) {
            Modo.CONVIDADO -> {
                aguardando = true
                sala?.enviarAcao(acao.tipo(), acao.argumentos())
            }

            Modo.ANFITRIAO -> if (atual != null) distribuir(atual.executar(0, acao), "JOGADA")

            Modo.LOCAL -> if (atual != null) {
                val entrega = atual.executar(0, acao, anunciarVez = false).getValue(0)
                var fala = entrega.fala
                if (entrega.ok && acao is Acao.Descartar && !atual.partida.terminada) {
                    fala += " " + jogarComputador().joinToString(" ") + fraseDaVezSePrecisa(atual.partida)
                }
                aplicarJogada(atual.partida.visaoPara(0), fala, entrega.foco)
            }
        }
    }

    private fun fraseDaVezSePrecisa(partida: Partida): String =
        if (partida.terminada) "" else " Sua vez. Compre do bolo ou pegue o descarte."

    /** Joga a vez do computador e devolve o que ele fez. Se ele travar, a partida termina empatada. */
    private fun jogarComputador(): List<String> {
        val partida = mesa?.partida ?: return emptyList()
        val falas = Computador.jogarVez(partida).toMutableList()
        if (!partida.terminada && partida.jogadorDaVez != 0) {
            partida.declararEmpate()
            falas += "Não há mais cartas para continuar. A partida terminou empatada."
        }
        return falas
    }

    /** Desenha a visão nova, narra o que aconteceu e, se pedido, leva o foco do TalkBack. */
    private fun aplicarJogada(nova: VisaoDoJogo, fala: String, foco: String) {
        aguardando = false
        sons.aoMudarAVisao(visao, nova) { atraso, tocar -> handler.postDelayed(tocar, atraso) }
        visao = nova
        atualizar()
        anunciar(fala) { focarEm(foco) }
    }

    private fun focarEm(foco: String) {
        if (fimDeJogo()) {
            focar(tvStatus)
            return
        }
        when {
            foco == "mao" -> focar(tvTituloMao)
            foco == "status" -> focar(tvStatus)
            foco.startsWith("carta:") -> {
                val carta = try {
                    Carta.deCodigo(foco.removePrefix("carta:"))
                } catch (e: Exception) {
                    null
                }
                focar(if (carta != null) botoesDeCarta[carta] else tvTituloMao)
            }
        }
    }

    private fun aoTocarCarta(carta: Carta) {
        diag.registrar("toque na carta ${carta.nomeFalado}")
        val v = visao ?: return
        if (bloqueado() || v.fimDeJogo) return
        if (!v.suaVez || v.fase != Fase.JOGAR) {
            anunciar(if (v.suaVez) "Primeiro compre do bolo ou pegue o descarte." else "Ainda não é a sua vez.") {}
            return
        }
        val botao = botoesDeCarta[carta] ?: return
        sons.tocar("selecionar", 0.7f)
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

    private fun fimDeJogo(): Boolean = visao?.fimDeJogo ?: false

    private fun fraseDaVez(): String =
        if (fimDeJogo()) "" else " Sua vez. Compre do bolo ou pegue o descarte."

    private fun textoDaSituacao(v: VisaoDoJogo): String =
        when {
            v.vencedor == v.meuIndice -> "Fim de jogo. Você ganhou!"
            v.vencedor >= 0 -> "Fim de jogo. ${v.nomes[v.vencedor]} ganhou." + esperaDoAnfitriao()
            v.empate -> "Fim de jogo. Empate." + esperaDoAnfitriao()
            !v.suaVez -> "Vez de ${v.nomes[v.vezDe]}."
            v.fase == Fase.COMPRAR -> "Sua vez. Compre do bolo ou pegue o descarte."
            else -> "Selecione cartas e baixe um jogo, ou descarte uma carta."
        }

    private fun esperaDoAnfitriao(): String =
        if (modo == Modo.CONVIDADO) " Aguarde o anfitrião começar outra partida." else ""

    /** Atualiza só o que mudou. Reescrever itens iguais faz o TalkBack largar o foco. */
    private fun atualizar() {
        val v = visao ?: return
        val topo = v.descarte
        definir(tvStatus, textoDaSituacao(v))
        val coringa = v.coringa
        definir(
            tvCoringa,
            if (coringa != null) "Cacheta. Coringa: ${coringa.nomeFalado}" else "Pife, sem coringa"
        )
        definir(
            tvMesa,
            "Descarte: ${topo?.nomeFalado ?: "vazio"}. Bolo: ${plural(v.cartasNoBolo, "carta", "cartas")}."
        )
        val desenhar = usarLeque()
        visivel(mesaVisual, desenhar)
        if (desenhar) {
            pintarBolo(cartaBolo, v.cartasNoBolo)
            pintarCarta(cartaDescarte, topo)
            visivel(espacoDoCoringa, coringa != null)
            if (coringa != null) pintarCarta(cartaDoCoringa, coringa, destaque = true)
        }
        val total = v.nomes.size
        for (k in 0 until tvAdversarios.size) {
            val tv = tvAdversarios[k]
            if (k + 1 < total) {
                val i = (v.meuIndice + k + 1) % total
                visivel(tv, true)
                definir(
                    tv,
                    "${v.nomes[i]}, ${plural(v.quantidadeNaMao[i], "carta", "cartas")} na mão. " +
                        "Jogos na mesa: ${descreverJogos(v.jogosNaMesa[i])}"
                )
            } else {
                visivel(tv, false)
            }
        }
        definir(tvMeusJogos, "Seus jogos na mesa: ${descreverJogos(v.jogosNaMesa[v.meuIndice])}")
        atualizarMao(v)

        val vez = v.suaVez
        visivel(btnComprar, vez && v.fase == Fase.COMPRAR)
        visivel(btnPegar, vez && v.fase == Fase.COMPRAR && topo != null)
        visivel(btnBaixar, vez && v.fase == Fase.JOGAR)
        visivel(btnDescartar, vez && v.fase == Fase.JOGAR)
        // Contra o computador e no anfitrião, a pessoa pode começar outra; os amigos esperam.
        visivel(btnNova, v.fimDeJogo && modo != Modo.CONVIDADO)
        visivel(btnMenu, v.fimDeJogo)
        definir(btnNova, if (modo == Modo.ANFITRIAO) "Jogar de novo" else "Nova partida")
        definir(btnMenu, if (modo == Modo.LOCAL) "Trocar de jogo" else "Voltar à sala")
        if (topo != null) definir(btnPegar, "Pegar descarte: ${topo.nomeFalado}")
        visivel(btnCompartilhar, diag.temRegistros)
    }

    /** Mantém um botão fixo para cada carta: só entra quem chegou e só sai quem foi embora. */
    private fun atualizarMao(v: VisaoDoJogo) {
        val desejadas = v.minhaMao
        val leque = usarLeque()
        val destino: ViewGroup = if (leque) lequeMao else gridMao
        val outro: ViewGroup = if (leque) gridMao else lequeMao

        visivel(rolagemLeque, leque)
        visivel(gridMao, !leque)
        if (outro.childCount > 0) outro.removeAllViews() // só ao trocar de aparência

        for (carta in botoesDeCarta.keys.filter { it !in desejadas }) {
            botoesDeCarta.remove(carta)?.let { (it.parent as? ViewGroup)?.removeView(it) }
            selecionadas.remove(carta)
        }
        for (carta in desejadas) {
            if (carta !in botoesDeCarta) botoesDeCarta[carta] = criarBotaoDeCarta(carta)
        }

        val esperado = desejadas.map { botoesDeCarta.getValue(it) }
        val atual = (0 until destino.childCount).map { destino.getChildAt(it) }
        if (atual != esperado) {
            destino.removeAllViews()
            for ((i, botao) in esperado.withIndex()) {
                botao.layoutParams = if (leque) parametrosDoLeque(i) else parametrosDaGrade()
                destino.addView(botao)
            }
        }
        posicionarCartas(esperado, leque)
    }

    private fun parametrosDaGrade() =
        GridLayout.LayoutParams(
            GridLayout.spec(GridLayout.UNDEFINED),
            GridLayout.spec(GridLayout.UNDEFINED, 1f)
        ).apply {
            width = 0
            height = WRAP
            setMargins(dp(3), dp(3), dp(3), dp(3))
            setGravity(Gravity.FILL_HORIZONTAL)
        }

    private fun parametrosDoLeque(indice: Int) =
        LinearLayout.LayoutParams(dp(64), dp(96)).apply {
            if (indice > 0) leftMargin = -dp(26)
        }

    /** No leque as cartas giram a partir de baixo; as selecionadas sobem. Na grade, ficam retas. */
    private fun posicionarCartas(botoes: List<Button>, leque: Boolean) {
        val n = botoes.size
        for ((i, botao) in botoes.withIndex()) {
            val carta = botoesDeCarta.entries.firstOrNull { it.value === botao }?.key
            val selecionada = carta != null && carta in selecionadas
            if (!leque) {
                botao.rotation = 0f
                botao.translationY = 0f
                botao.elevation = 0f
                continue
            }
            val meio = (n - 1) / 2f
            val desvio = i - meio
            botao.pivotX = dp(32).toFloat()
            botao.pivotY = dp(96).toFloat()
            botao.rotation = desvio * 4.5f
            botao.translationY = desvio * desvio * dp(1) * 0.8f - if (selecionada) dp(18) else 0
            botao.elevation = i.toFloat()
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
            setOnClickListener { aoTocarCarta(carta) }
            estilizar(this, carta, false)
        }

    private fun descricaoDaCarta(carta: Carta): String =
        carta.nomeFalado + if (carta == visao?.coringa) ", coringa" else ""

    private fun marcar(botao: Button, carta: Carta, selecionada: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            // Só diz "selecionada" quando está selecionada: sem ruído nas outras cartas.
            botao.stateDescription = if (selecionada) "selecionada" else null
        } else {
            botao.contentDescription = descricaoDaCarta(carta) + if (selecionada) ", selecionada" else ""
        }
        estilizar(botao, carta, selecionada)
        if (lequeMao.indexOfChild(botao) >= 0) {
            posicionarCartas((0 until lequeMao.childCount).map { lequeMao.getChildAt(it) as Button }, true)
        }
    }

    private fun estilizar(botao: Button, carta: Carta, selecionada: Boolean) {
        val vermelho = carta.naipe == Naipe.OUROS || carta.naipe == Naipe.COPAS
        botao.setTextColor(if (vermelho) COR_VERMELHO else Color.BLACK)
        val coringa = carta == visao?.coringa
        val borda = if (coringa) COR_CORINGA else COR_BORDA
        botao.background = if (selecionada) {
            fundo(COR_SELECAO, Color.WHITE, 4)
        } else {
            fundo(Color.WHITE, borda, if (coringa) 4 else 2)
        }
    }

    // ---------- foco e voz ----------

    /** Fala o texto e só depois de a voz terminar chama [depois]. Enquanto isso, ignora toques. */
    private fun anunciar(texto: String, depois: () -> Unit) {
        falasPendentes++
        ocupado = true
        voz.falar(texto) {
            falasPendentes--
            ocupado = falasPendentes > 0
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
        val rotulo = "Registrar o foco do TalkBack: ${if (diag.ativo) "ligado" else "desligado"}"
        definir(btnDiag, rotulo)
        definir(btnDiagBt, rotulo)
        visivel(btnCompartilhar, diag.temRegistros)
        visivel(btnCompartilharBt, diag.temRegistros)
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
        private const val REQ_PERMISSOES = 71
        private const val REQ_VISIVEL = 72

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
