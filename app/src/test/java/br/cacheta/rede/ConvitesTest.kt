package br.cacheta.rede

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ConvitesTest {

    @Test
    fun montaELeOConvite() {
        val linha = Convites.montar("Ciel", "K7M2QXA", "ABCDE")
        val c = Convites.interpretar(linha)
        assertNotNull(c)
        assertEquals("Ciel", c!!.nome)
        assertEquals("K7M2QXA", c.codigoDoAmigo)
        assertEquals("ABCDE", c.sala)
    }

    @Test
    fun recusaLinhasMalFormadas() {
        assertNull(Convites.interpretar("OLA|Ciel"))
        assertNull(Convites.interpretar("CONVITE|Ciel|K7M2QXA"))
        assertNull(Convites.interpretar("CONVITE|Ciel|CURTO|ABCDE"))
        assertNull(Convites.interpretar("CONVITE|Ciel|K7M2QXA|ABC"))
        assertNull(Convites.interpretar("CONVITE||K7M2QXA|ABCDE"))
    }

    @Test
    fun nomeComBarraNaoQuebraOConvite() {
        val c = Convites.interpretar(Convites.montar("A|B;C", "K7M2QXA", "abcde"))
        assertNotNull(c)
        assertEquals("ABCDE", c!!.sala)
    }
}
