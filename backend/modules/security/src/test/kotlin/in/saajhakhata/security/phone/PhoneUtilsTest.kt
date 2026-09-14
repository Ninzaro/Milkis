package `in`.saajhakhata.security.phone

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class PhoneUtilsTest {

    @Test
    fun `normalizes valid 10-digit mobile number`() {
        assertThat(PhoneUtils.normalizeInE164("9876543210")).isEqualTo("+919876543210")
    }

    @Test
    fun `normalizes number with leading plus 91`() {
        assertThat(PhoneUtils.normalizeInE164("+919876543210")).isEqualTo("+919876543210")
    }

    @Test
    fun `normalizes number with 91 prefix without plus`() {
        assertThat(PhoneUtils.normalizeInE164("919876543210")).isEqualTo("+919876543210")
    }

    @Test
    fun `normalizes number with leading zero trunk prefix`() {
        assertThat(PhoneUtils.normalizeInE164("09876543210")).isEqualTo("+919876543210")
    }

    @Test
    fun `strips whatsapp prefix, spaces, dashes, and parens`() {
        assertThat(PhoneUtils.normalizeInE164("whatsapp:+91 98765-43210")).isEqualTo("+919876543210")
        assertThat(PhoneUtils.normalizeInE164("+91 (987) 654-3210")).isEqualTo("+919876543210")
    }

    @ParameterizedTest
    @ValueSource(strings = [
        "1234567890",      // Invalid start digit (not 6-9)
        "0112345678",      // Delhi landline with STD code
        "+12025550123",    // US phone number
        "987654321",       // 9 digits (too short)
        "987654321000",    // 12 digits (too long)
        "abcdefghij",      // Letters
        "",                // Blank
        "   "
    ])
    fun `rejects invalid or non-mobile numbers`(input: String) {
        assertThat(PhoneUtils.normalizeInE164(input)).isNull()
        assertThat(PhoneUtils.isValidE164(input)).isFalse()
    }
}
