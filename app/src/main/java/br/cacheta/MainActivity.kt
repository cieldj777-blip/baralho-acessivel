package br.cacheta

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.cacheta.regras.Partida

/**
 * Tela de teste (versão 0.1): só mostra que o app abre e que as regras funcionam.
 * A tela de jogo de verdade, com a acessibilidade do guia, vem depois.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                TelaDeTeste()
            }
        }
    }
}

@Composable
private fun TelaDeTeste() {
    var partida by remember { mutableStateOf<Partida?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "Cacheta acessível",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() }
        )

        Button(onClick = { partida = Partida(listOf("Você", "Computador")) }) {
            Text("Nova partida")
        }

        val atual = partida
        if (atual != null) {
            Text(
                text = "Coringa: ${atual.coringa.nomeFalado}",
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "Suas cartas",
                modifier = Modifier.semantics { heading() }
            )
            for (carta in atual.maoOrdenada(atual.jogadores[0])) {
                Text(text = carta.nomeFalado)
            }
            Text(text = "Cartas no bolo: ${atual.cartasNoBolo}")
        }
    }
}
