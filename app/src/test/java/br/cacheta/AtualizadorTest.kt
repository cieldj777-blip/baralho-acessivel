package br.cacheta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AtualizadorTest {
    @Test
    fun tagParaNumero() {
        assertEquals("8", "v0.1-8".substringAfterLast('-'))
        assertEquals(null, "v0.1-x".substringAfterLast('-').toIntOrNull())
        assertTrue("cacheta-acessivel.apk".endsWith(".apk"))
    }
}
