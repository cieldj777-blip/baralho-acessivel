package br.cacheta.rede

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmigosTest {

    private fun novos(): Amigos {
        var texto = ""
        return Amigos({ texto }, { texto = it })
    }

    @Test
    fun codigoGeradoTemSeteCaracteresValidos() {
        repeat(50) {
            val c = Amigos.gerarCodigo()
            assertEquals(Amigos.TAMANHO_DO_CODIGO, c.length)
            assertTrue(c.none { it in "01OI" })
            assertEquals(c, Amigos.normalizar(c))
        }
    }

    @Test
    fun adicionaListaERemove() {
        val a = novos()
        assertNull(a.adicionar("k7m2qxa", "Ana", "ZZZZZZZ"))
        assertNull(a.adicionar(" B2C3D4E ", "Bia", "ZZZZZZZ"))
        assertEquals(listOf("Ana" to "K7M2QXA", "Bia" to "B2C3D4E"), a.lista().map { it.nome to it.codigo })
        a.remover("K7M2QXA")
        assertEquals(listOf("Bia"), a.lista().map { it.nome })
    }

    @Test
    fun recusaCodigoCurtoProprioENomeVazio() {
        val a = novos()
        assertNotNull(a.adicionar("ABC", "Ana", "ZZZZZZZ"))
        assertNotNull(a.adicionar("ZZZZZZZ", "Eu", "ZZZZZZZ"))
        assertNotNull(a.adicionar("K7M2QXA", "  ", "ZZZZZZZ"))
        assertTrue(a.lista().isEmpty())
    }

    @Test
    fun mesmoCodigoTrocaONome() {
        val a = novos()
        a.adicionar("K7M2QXA", "Ana", "ZZZZZZZ")
        a.adicionar("K7M2QXA", "Aninha", "ZZZZZZZ")
        assertEquals(listOf("Aninha"), a.lista().map { it.nome })
    }

    @Test
    fun nomeComSeparadoresNaoQuebraALista() {
        val a = novos()
        a.adicionar("K7M2QXA", "Ana;Maria|x", "ZZZZZZZ")
        assertEquals(1, a.lista().size)
        assertEquals("K7M2QXA", a.lista()[0].codigo)
    }
}
