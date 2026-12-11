package br.cacheta

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import br.cacheta.regras.Carta
import br.cacheta.regras.Destino
import br.cacheta.regras.Naipe
import br.cacheta.regras.Origem
import br.cacheta.regras.Paciencia
import br.cacheta.regras.vermelho
import kotlin.random.Random

/**
 * Paciência clássica (Klondike), sozinho.
 *
 * Duas aparências, escolhidas pelo leitor de tela:
 * - sem TalkBack: as sete colunas lado a lado, com as cartas sobrepostas, como na mesa;
 * - com TalkBack: uma lista, com um título por coluna e botões grandes, fácil de percorrer.
 *
 * Como jogar: toque numa carta (ou no descarte, ou numa fundação) para selecionar e depois
 * toque no destino (uma coluna, uma carta de outra coluna, ou uma fundação).
 */
class PacienciaActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val diag = Diagnostico()
    private lateinit var voz: Voz
    private lateinit var sons: Sons

    private lateinit var jogo: Paciencia
    private var visual = true
    private var selecao: Origem? = null
    private var ocupado = false
    private var falasPendentes = 0
    private var tokenFoco = 0

    private lateinit var tvStatus: TextView
    private lateinit var btnBolo: Button
    private lateinit var btnDescarte: Button
    private lateinit var fundacoes: List<Button>
    private lateinit var cabecalhos: List<TextView>
    private lateinit var colunasLayout: List<LinearLayout>
    private lateinit var vazias: List<Button>
    private lateinit var btnCompras: Button
    private val botoesDeCarta = HashMap<Carta, Button>()
    private val costas = List(7) { ArrayList<View>() }

    private val prefs get() = getSharedPreferences("cacheta", MODE_PRIVATE)
    private var cartasPorCompra: Int
        get() = prefs.getInt("paciencia_compra", 1)
        set(valor) = prefs.edit().putInt("paciencia_compra", valor).apply()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voz = Voz(this, diag, prefs.getString("motor", null))
        sons = Sons(this)
        sons.ligados = prefs.getBoolean("sons", true)
        visual = !voz.leitorDeTelaLigado()

        val salvo = jogoAtual
        val continuando = salvo != null && !salvo.ganhou
        jogo = if (continuando) salvo!! else Paciencia(Random.Default, cartasPorCompra)
        jogoAtual = jogo

        setContentView(montarTela())
        atualizar()
        val abertura = if (continuando) {
            "Paciência. Continuando a partida de antes."
        } else {
            sons.tocar("embaralhar")
            "Nova paciência. O bolo vira ${jogo.cartasPorCompra} ${if (jogo.cartasPorCompra == 1) "carta" else "cartas"} por vez."
        }
        anunciar(abertura) {}
    }

    override fun onResume() {
        super.onResume()
        val agora = !voz.leitorDeTelaLigado()
        if (agora != visual && ::tvStatus.isInitialized) {
            visual = agora
            botoesDeCarta.clear()
            setContentView(montarTela())
            atualizar()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        voz.encerrar()
        sons.encerrar()
        super.onDestroy()
    }

    // ---------- montagem da tela ----------

    private fun montarTela(): View {
        val conteudo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(12), dp(8), dp(24))
        }
        tvStatus = texto(18f, titulo = true)
        conteudo.addView(tvStatus, LinearLayout.LayoutParams(MATCH, WRAP))

        // bolo, descarte e fundações
        btnBolo = botaoDeCima { aoTocarBolo() }
        btnDescarte = botaoDeCima { aoTocarDescarte() }
        fundacoes = Naipe.values().map { naipe -> botaoDeCima { aoTocarFundacao(naipe) } }

        if (visual) {
            val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            linha.addView(btnBolo)
            linha.addView(btnDescarte)
            linha.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 0.5f))
            for (b in fundacoes) linha.addView(b)
            conteudo.addView(linha, LinearLayout.LayoutParams(MATCH, WRAP))
        } else {
            conteudo.addView(titulo("Bolo e descarte"))
            conteudo.addView(btnBolo)
            conteudo.addView(btnDescarte)
            conteudo.addView(titulo("Fundações"))
            for (b in fundacoes) conteudo.addView(b)
        }

        // ações
        val ajuda = botaoAcao("Jogadas possíveis") { falarJogadas() }
        val automatico = botaoAcao("Mandar para a fundação") { mandarParaFundacao() }
        val desfazer = botaoAcao("Desfazer") { desfazer() }
        if (visual) {
            val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (b in listOf(ajuda, automatico, desfazer)) {
                b.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(2), dp(8), dp(2), 0) }
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                linha.addView(b)
            }
            conteudo.addView(linha, LinearLayout.LayoutParams(MATCH, WRAP))
        } else {
            conteudo.addView(titulo("Ajuda"))
            for (b in listOf(ajuda, automatico, desfazer)) conteudo.addView(b)
            conteudo.addView(titulo("Colunas"))
        }

        // colunas
        val cabecalhosNovos = ArrayList<TextView>()
        val colunasNovas = ArrayList<LinearLayout>()
        val vaziasNovas = ArrayList<Button>()
        val areaDasColunas = LinearLayout(this).apply {
            orientation = if (visual) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        }
        for (c in 0 until 7) {
            val coluna = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val cabecalho = texto(18f, titulo = true).apply { if (visual) visibility = View.GONE }
            cabecalhosNovos.add(cabecalho)
            colunasNovas.add(coluna)
            vaziasNovas.add(botaoVazio(c))
            areaDasColunas.addView(
                coluna,
                if (visual) {
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(2), dp(10), dp(2), 0) }
                } else {
                    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
                }
            )
        }
        cabecalhos = cabecalhosNovos
        colunasLayout = colunasNovas
        vazias = vaziasNovas
        conteudo.addView(areaDasColunas, LinearLayout.LayoutParams(MATCH, WRAP))

        // fim
        if (!visual) conteudo.addView(titulo("Partida"))
        conteudo.addView(botaoAcao("Nova paciência") { novaPartida() })
        btnCompras = botaoAcao(rotuloDasCompras()) { alternarCompras() }
        conteudo.addView(btnCompras)
        conteudo.addView(botaoAcao("Voltar ao menu") { finish() })

        return ScrollView(this).apply {
            setBackgroundColor(COR_FUNDO)
            addView(conteudo)
        }
    }

    private fun botaoDeCima(aoClicar: () -> Unit): Button =
        Button(this).apply {
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            stateListAnimator = null
            setOnClickListener { aoClicar() }
            if (visual) {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(0, 0, 0, 0)
                minimumWidth = 0
                minimumHeight = 0
                layoutParams = LinearLayout.LayoutParams(0, dp(64), 1f).apply { setMargins(dp(2), dp(4), dp(2), dp(4)) }
            } else {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                minimumHeight = dp(56)
                layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
            }
        }

    private fun botaoVazio(coluna: Int): Button =
        Button(this).apply {
            isAllCaps = false
            stateListAnimator = null
            setOnClickListener { aoTocarColunaVazia(coluna) }
            if (visual) {
                text = "—"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                minimumWidth = 0
                minimumHeight = 0
                setPadding(0, 0, 0, 0)
            } else {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                minimumHeight = dp(56)
            }
            background = fundo(Color.TRANSPARENT, Color.parseColor("#9E9E9E"), 2)
            setTextColor(Color.WHITE)
            contentDescription = "Coluna ${coluna + 1}, vazia"
        }

    private fun criarBotaoDeCarta(carta: Carta, coluna: Int, indice: Int): Button =
        Button(this).apply {
            isAllCaps = false
            stateListAnimator = null
            typeface = Typeface.DEFAULT_BOLD
            text = if (visual) rotulo(carta) else carta.nomeFalado
            setOnClickListener { aoTocarCarta(carta) }
            if (visual) {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.TOP or Gravity.START
                setPadding(dp(3), dp(2), 0, 0)
                minimumWidth = 0
                minimumHeight = 0
            } else {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                minimumHeight = dp(56)
            }
            estilizar(this, carta, false)
        }

    // ---------- toques ----------

    private fun aoTocarCarta(carta: Carta) {
        if (ocupado) return
        val posicao = posicaoDaCarta(carta) ?: return
        val (coluna, indice) = posicao
        val origemDoToque = Origem.Coluna(coluna, indice)
        val atual = selecao
        when {
            atual == null -> selecionar(origemDoToque)
            atual == origemDoToque -> cancelarSelecao()
            atual is Origem.Coluna && atual.coluna == coluna -> selecionar(origemDoToque)
            else -> tentar(atual, Destino.Coluna(coluna))
        }
    }

    private fun aoTocarColunaVazia(coluna: Int) {
        if (ocupado) return
        val atual = selecao
        if (atual == null) {
            anunciar("Coluna ${coluna + 1} vazia. Selecione um Rei para colocar aqui.") {}
        } else {
            tentar(atual, Destino.Coluna(coluna))
        }
    }

    private fun aoTocarDescarte() {
        if (ocupado) return
        if (jogo.descarte.isEmpty()) {
            anunciar("O descarte está vazio. Compre do bolo.") {}
        } else if (selecao == Origem.Descarte) {
            cancelarSelecao()
        } else {
            selecionar(Origem.Descarte)
        }
    }

    private fun aoTocarFundacao(naipe: Naipe) {
        if (ocupado) return
        val atual = selecao
        if (atual == null) {
            if (jogo.fundacao(naipe) == 0) {
                anunciar("A fundação de ${naipe.nome} está vazia. Ela começa com o Ás.") {}
            } else {
                selecionar(Origem.Fundacao(naipe))
            }
            return
        }
        if (atual == Origem.Fundacao(naipe)) {
            cancelarSelecao()
            return
        }
        val carta = jogo.cartasDa(atual)?.firstOrNull() ?: return
        if (carta.naipe != naipe) {
            anunciar("${carta.nomeFalado} é de ${carta.naipe.nome}. Esta é a fundação de ${naipe.nome}.") {}
            return
        }
        tentar(atual, Destino.Fundacao)
    }

    private fun aoTocarBolo() {
        if (ocupado) return
        selecao = null
        val r = jogo.comprar()
        if (r.ok) sons.tocar("comprar")
        atualizar()
        anunciar(r.mensagem + avisoDeFim()) { if (r.ok) focar(btnDescarte) }
    }

    private fun selecionar(origem: Origem) {
        val cartas = jogo.cartasDa(origem) ?: return
        selecao = origem
        sons.tocar("selecionar", 0.7f)
        atualizar()
        val extra = if (cartas.size > 1) " e mais ${cartas.size - 1}" else ""
        anunciar("${cartas.first().nomeFalado}$extra, selecionada. Toque no destino.") {}
    }

    private fun cancelarSelecao() {
        selecao = null
        atualizar()
        anunciar("Seleção cancelada.") {}
    }

    private fun tentar(origem: Origem, destino: Destino) {
        val r = jogo.mover(origem, destino)
        if (!r.ok) {
            val carta = jogo.cartasDa(origem)?.firstOrNull()
            anunciar(r.mensagem + if (carta != null) " Continua selecionada: ${carta.nomeFalado}." else "") {}
            return
        }
        selecao = null
        sons.tocar(if (destino is Destino.Fundacao) "baixar" else "descartar")
        atualizar()
        val carta = r.carta
        val alvo: View? = when {
            carta == null -> null
            destino is Destino.Fundacao -> fundacoes[carta.naipe.ordinal]
            else -> botoesDeCarta[carta]
        }
        anunciar(r.mensagem + avisoDeFim()) { focar(alvo) }
        if (jogo.ganhou) handler.postDelayed({ sons.tocar("vitoria") }, 500)
    }

    private fun mandarParaFundacao() {
        if (ocupado) return
        selecao = null
        val falas = ArrayList<String>()
        var moveu = true
        var voltas = 0
        while (moveu && voltas++ < 60) {
            moveu = false
            if (jogo.topoDoDescarte != null) {
                val r = jogo.mover(Origem.Descarte, Destino.Fundacao)
                if (r.ok) {
                    falas.add(r.mensagem)
                    moveu = true
                }
            }
            for (c in 0 until 7) {
                val coluna = jogo.colunas[c]
                if (coluna.isEmpty()) continue
                val r = jogo.mover(Origem.Coluna(c, coluna.size - 1), Destino.Fundacao)
                if (r.ok) {
                    falas.add(r.mensagem)
                    moveu = true
                }
            }
        }
        atualizar()
        if (falas.isEmpty()) {
            anunciar("Nenhuma carta pode ir para a fundação agora.") {}
        } else {
            sons.tocar("baixar")
            anunciar(falas.joinToString(" ") + avisoDeFim()) {}
            if (jogo.ganhou) handler.postDelayed({ sons.tocar("vitoria") }, 500)
        }
    }

    private fun desfazer() {
        if (ocupado) return
        selecao = null
        val r = jogo.desfazer()
        atualizar()
        anunciar(r.mensagem) {}
    }

    private fun falarJogadas() {
        if (ocupado) return
        val lista = jogo.jogadasPossiveis()
        val texto = when {
            jogo.ganhou -> "Você já ganhou."
            jogo.semJogadas -> "Parece que não há mais jogadas. Você pode desfazer ou começar uma nova paciência."
            lista.size <= 5 -> "Jogadas possíveis: " + lista.joinToString(" ")
            else -> "Jogadas possíveis: " + lista.take(5).joinToString(" ") + " E mais ${lista.size - 5}."
        }
        anunciar(texto) {}
    }

    private fun novaPartida() {
        if (ocupado) return
        jogo = Paciencia(Random.Default, cartasPorCompra)
        jogoAtual = jogo
        selecao = null
        botoesDeCarta.values.forEach { (it.parent as? ViewGroup)?.removeView(it) }
        botoesDeCarta.clear()
        sons.tocar("embaralhar")
        atualizar()
        anunciar("Nova paciência. O bolo vira ${jogo.cartasPorCompra} ${if (jogo.cartasPorCompra == 1) "carta" else "cartas"} por vez.") {
            focar(tvStatus)
        }
    }

    private fun rotuloDasCompras(): String =
        "Cartas por compra: $cartasPorCompra. Toque para trocar; vale na próxima paciência."

    private fun alternarCompras() {
        cartasPorCompra = if (cartasPorCompra == 1) 3 else 1
        definir(btnCompras, rotuloDasCompras())
        voz.falar(rotuloDasCompras())
    }

    private fun avisoDeFim(): String =
        if (!jogo.ganhou && jogo.semJogadas) " Parece que não há mais jogadas. Você pode desfazer ou começar outra paciência." else ""

    private fun posicaoDaCarta(carta: Carta): Pair<Int, Int>? {
        for ((c, coluna) in jogo.colunas.withIndex()) {
            val i = coluna.indexOfFirst { it.carta == carta && it.paraCima }
            if (i >= 0) return Pair(c, i)
        }
        return null
    }

    // ---------- atualização da tela ----------

    private fun atualizar() {
        val selecionadaCartas = selecao?.let { jogo.cartasDa(it) }.orEmpty()
        val situacao = when {
            jogo.ganhou -> "Parabéns! Você completou a paciência, em ${jogo.jogadas} jogadas."
            else -> "Paciência. Bolo: ${jogo.bolo.size} cartas. Jogadas: ${jogo.jogadas}." +
                if (selecionadaCartas.isNotEmpty()) " Selecionada: ${selecionadaCartas.first().nomeFalado}." else ""
        }
        definir(tvStatus, situacao)

        // bolo
        val bolo = jogo.bolo.size
        definir(btnBolo, if (visual) (if (bolo > 0) "BOLO\n$bolo" else "↻") else when {
            bolo > 0 -> "Comprar do bolo: $bolo cartas"
            jogo.descarte.isNotEmpty() -> "Bolo vazio. Voltar o descarte para o bolo"
            else -> "Bolo e descarte vazios"
        })
        descrever(btnBolo, when {
            bolo > 0 -> "Bolo, $bolo cartas. Toque para comprar."
            jogo.descarte.isNotEmpty() -> "Bolo vazio. Toque para voltar o descarte para o bolo."
            else -> "Bolo e descarte vazios."
        })
        pintar(btnBolo, Color.parseColor("#1A237E"), Color.WHITE, false)

        // descarte
        val topo = jogo.topoDoDescarte
        val descarteSelecionado = selecao == Origem.Descarte
        if (topo != null) {
            definir(btnDescarte, if (visual) rotulo(topo) else "Descarte: ${topo.nomeFalado}")
            descrever(btnDescarte, "Descarte: ${topo.nomeFalado}. ${jogo.descarte.size} cartas.")
            pintarCarta(btnDescarte, topo, descarteSelecionado)
        } else {
            definir(btnDescarte, if (visual) "—" else "Descarte vazio")
            descrever(btnDescarte, "Descarte vazio")
            pintar(btnDescarte, Color.TRANSPARENT, Color.WHITE, false)
        }
        marcarSelecao(btnDescarte, descarteSelecionado)

        // fundações
        for (naipe in Naipe.values()) {
            val botao = fundacoes[naipe.ordinal]
            val valor = jogo.fundacao(naipe)
            val selecionada = selecao == Origem.Fundacao(naipe)
            if (valor == 0) {
                definir(botao, if (visual) simbolo(naipe) else "Fundação de ${naipe.nome}, vazia")
                descrever(botao, "Fundação de ${naipe.nome}, vazia")
                pintar(botao, Color.TRANSPARENT, if (naipe.vermelho) COR_VERMELHO_CLARO else Color.WHITE, selecionada)
            } else {
                val carta = Carta(valor, naipe)
                definir(botao, if (visual) rotulo(carta) else "Fundação de ${naipe.nome}: ${carta.nomeFalado}")
                descrever(botao, "Fundação de ${naipe.nome}, até ${carta.nomeFalado}")
                pintarCarta(botao, carta, selecionada)
            }
            marcarSelecao(botao, selecionada)
        }

        atualizarColunas()
    }

    private fun atualizarColunas() {
        val presentes = HashSet<Carta>()
        for ((c, coluna) in jogo.colunas.withIndex()) {
            val selecaoDaColuna = (selecao as? Origem.Coluna)?.takeIf { it.coluna == c }?.indice
            val viradas = coluna.count { !it.paraCima }
            val faceUp = coluna.size - viradas
            definir(
                cabecalhos[c],
                "Coluna ${c + 1}. " + when {
                    coluna.isEmpty() -> "Vazia."
                    viradas == 0 -> "${faceUp} cartas à mostra."
                    else -> "$viradas ${if (viradas == 1) "carta virada" else "cartas viradas"} para baixo, $faceUp à mostra."
                }
            )

            val esperado = ArrayList<View>()
            esperado.add(cabecalhos[c])
            if (coluna.isEmpty()) {
                esperado.add(vazias[c])
            } else {
                var k = 0
                for ((i, p) in coluna.withIndex()) {
                    if (!p.paraCima) {
                        if (visual) esperado.add(costaNumero(c, k++))
                        continue
                    }
                    presentes.add(p.carta)
                    val botao = botoesDeCarta.getOrPut(p.carta) { criarBotaoDeCarta(p.carta, c, i) }
                    val depois = coluna.size - 1 - i
                    descrever(
                        botao,
                        "${p.carta.nomeFalado}, coluna ${c + 1}" +
                            if (depois == 0) ", última da coluna" else ", seguida de $depois ${if (depois == 1) "carta" else "cartas"}"
                    )
                    val selecionada = selecaoDaColuna != null && i >= selecaoDaColuna
                    pintarCarta(botao, p.carta, selecionada)
                    marcarSelecao(botao, selecionada && i == selecaoDaColuna)
                    esperado.add(botao)
                }
            }

            val layout = colunasLayout[c]
            val atual = (0 until layout.childCount).map { layout.getChildAt(it) }
            if (atual != esperado) {
                layout.removeAllViews()
                var anteriorEraCarta = false
                for (v in esperado) {
                    val params = LinearLayout.LayoutParams(MATCH, alturaDe(v)).apply {
                        topMargin = when {
                            v === cabecalhos[c] -> 0
                            visual && v is Button && v !== vazias[c] && anteriorEraCarta -> -dp(40)
                            visual -> dp(2)
                            else -> dp(4)
                        }
                    }
                    (v.parent as? ViewGroup)?.removeView(v)
                    layout.addView(v, params)
                    anteriorEraCarta = v is Button && v !== vazias[c]
                }
            }
        }
        // cartas que saíram da mesa
        for (carta in botoesDeCarta.keys.filter { it !in presentes }) {
            botoesDeCarta.remove(carta)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        }
    }

    private fun alturaDe(v: View): Int =
        when {
            v is TextView && v !is Button -> WRAP
            v is Button && visual -> dp(64)
            v is Button -> WRAP
            else -> dp(14)
        }

    private fun costaNumero(coluna: Int, k: Int): View {
        val lista = costas[coluna]
        while (lista.size <= k) {
            lista.add(
                View(this).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    background = fundo(Color.parseColor("#283593"), Color.WHITE, 1)
                }
            )
        }
        return lista[k]
    }

    // ---------- aparência e acessibilidade das cartas ----------

    private fun rotulo(carta: Carta): String = rotuloDoValor(carta.valor) + simbolo(carta.naipe)

    private fun pintarCarta(botao: Button, carta: Carta, selecionada: Boolean) =
        pintar(botao, Color.WHITE, if (carta.naipe.vermelho) COR_VERMELHO else Color.BLACK, selecionada)

    /** Só troca a aparência quando ela muda, para não incomodar o TalkBack. */
    private fun pintar(botao: Button, fundoCor: Int, textoCor: Int, selecionada: Boolean) {
        val chave = "$fundoCor/$textoCor/$selecionada"
        if (botao.tag == chave) return
        botao.tag = chave
        botao.setTextColor(textoCor)
        botao.background = if (selecionada) {
            fundo(COR_SELECAO, Color.WHITE, 3)
        } else {
            fundo(fundoCor, if (fundoCor == Color.TRANSPARENT) Color.parseColor("#9E9E9E") else COR_BORDA, 2)
        }
    }

    private fun estilizar(botao: Button, carta: Carta, selecionada: Boolean) = pintarCarta(botao, carta, selecionada)

    private fun descrever(botao: Button, texto: String) {
        if (botao.contentDescription?.toString() != texto) botao.contentDescription = texto
    }

    /** Diz "selecionada" só na carta marcada. */
    private fun marcarSelecao(botao: Button, selecionada: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val novo = if (selecionada) "selecionada" else null
            if (botao.stateDescription?.toString() != novo) botao.stateDescription = novo
        }
    }

    // ---------- voz e foco ----------

    private fun anunciar(texto: String, depois: () -> Unit) {
        falasPendentes++
        ocupado = true
        voz.falar(texto) {
            falasPendentes--
            ocupado = falasPendentes > 0
            depois()
        }
    }

    private fun focar(alvo: View?) {
        if (alvo == null || !voz.leitorDeTelaLigado()) return
        val meu = ++tokenFoco
        for (atraso in longArrayOf(0L, 250L, 700L, 1400L)) {
            handler.postDelayed({
                if (meu == tokenFoco) alvo.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
            }, atraso)
        }
    }

    // ---------- apoio ----------

    private fun texto(tamanho: Float = 18f, titulo: Boolean = false): TextView =
        TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, tamanho)
            setTextColor(if (titulo) COR_TITULO else Color.WHITE)
            if (titulo) {
                typeface = Typeface.DEFAULT_BOLD
                isAccessibilityHeading = true
            }
            setPadding(0, dp(8), 0, dp(4))
        }

    private fun titulo(rotulo: String): TextView = texto(20f, titulo = true).apply { text = rotulo }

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
            cornerRadius = dp(if (visual) 6 else 10).toFloat()
            setStroke(dp(espessuraDp), borda)
        }

    private fun definir(visao: TextView, novo: String) {
        if (visao.text.toString() != novo) visao.text = novo
    }

    private fun rotuloDoValor(valor: Int): String =
        when (valor) {
            1 -> "A"
            11 -> "J"
            12 -> "Q"
            13 -> "K"
            else -> valor.toString()
        }

    private fun simbolo(naipe: Naipe): String =
        when (naipe) {
            Naipe.PAUS -> "♣"
            Naipe.OUROS -> "♦"
            Naipe.COPAS -> "♥"
            Naipe.ESPADAS -> "♠"
        }

    private fun dp(valor: Int): Int = (valor * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        /** A partida continua se você sair para o menu e voltar. */
        private var jogoAtual: Paciencia? = null

        private val COR_FUNDO = Color.parseColor("#0B3D2E")
        private val COR_TITULO = Color.parseColor("#FFD54F")
        private val COR_BOTAO = Color.parseColor("#3949AB")
        private val COR_SELECAO = Color.parseColor("#FFD54F")
        private val COR_BORDA = Color.parseColor("#616161")
        private val COR_VERMELHO = Color.parseColor("#B00020")
        private val COR_VERMELHO_CLARO = Color.parseColor("#FF8A80")
    }
}
