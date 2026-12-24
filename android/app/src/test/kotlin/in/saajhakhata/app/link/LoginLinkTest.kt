package `in`.saajhakhata.app.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoginLinkTest {
    private val code = "Ab9_-".repeat(8) + "xyz"

    @Test
    fun `reads the code from a QR and from the web page's button`() {
        assertEquals(code, LoginLink.codeFrom("https://api.example.in/j#$code"))
        assertEquals(code, LoginLink.codeFrom("http://localhost:8080/j#$code"))
        assertEquals(code, LoginLink.codeFrom("saajhakhata://join?code=$code"))
    }

    @Test
    fun `ignores anything else`() {
        val others = listOf(null, "", "upi://pay?pa=someone@bank", "https://api.example.in/j#short", "https://api.example.in/x#$code", "$code")
        others.forEach { assertNull(it, LoginLink.codeFrom(it)) }
    }
}
