package `in`.saajhakhata.api.whatsapp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class WhatsAppInboundParserTest {

    private val parser = WhatsAppInboundParser()

    @Test
    fun `parses English and Hindi confirmations`() {
        val confirms = listOf(
            "haan", "ha", "yes", "OK", "okay", "confirm", "confirmed",
            "हाँ", "हां", "सत्यापित", "ठीक है", "सही है", "हा"
        )
        for (input in confirms) {
            val res = parser.parse(text = input, buttonPayload = null)
            assertThat(res).isInstanceOf(ParsedInboundIntent.Confirm::class.java)
        }
    }

    @Test
    fun `parses English and Hindi disputes`() {
        val disputes = listOf(
            "galat", "no", "wrong", "dispute", "not delivered",
            "गलत", "नहीं", "गलत है", "दूध नहीं मिला", "कम मिला"
        )
        for (input in disputes) {
            val res = parser.parse(text = input, buttonPayload = null)
            assertThat(res).isInstanceOf(ParsedInboundIntent.Dispute::class.java)
        }
    }

    @Test
    fun `parses interactive button payloads`() {
        val entryId = UUID.randomUUID()
        val res1 = parser.parse(text = null, buttonPayload = "CONFIRM_ALL")
        assertThat(res1).isInstanceOf(ParsedInboundIntent.Confirm::class.java)

        val res2 = parser.parse(text = null, buttonPayload = "CONFIRM_$entryId")
        assertThat(res2).isInstanceOf(ParsedInboundIntent.Confirm::class.java)
        assertThat((res2 as ParsedInboundIntent.Confirm).entryId).isEqualTo(entryId)

        val res3 = parser.parse(text = null, buttonPayload = "DISPUTE_$entryId")
        assertThat(res3).isInstanceOf(ParsedInboundIntent.Dispute::class.java)
        assertThat((res3 as ParsedInboundIntent.Dispute).entryId).isEqualTo(entryId)
    }

    @Test
    fun `parses skip and holiday requests`() {
        val skips = listOf(
            "skip", "chutti", "छुट्टी", "kal mat aana", "कल मत आना", "holiday", "pause"
        )
        for (input in skips) {
            val res = parser.parse(text = input, buttonPayload = null)
            assertThat(res).isInstanceOf(ParsedInboundIntent.Skip::class.java)
        }
    }

    @Test
    fun `parses Hindi fractional quantities`() {
        val halfLiter = parser.parse(text = "आधा लीटर दूध", buttonPayload = null)
        assertThat(halfLiter).isInstanceOf(ParsedInboundIntent.Intent::class.java)
        assertThat((halfLiter as ParsedInboundIntent.Intent).qtyMilli).isEqualTo(500L)

        val oneAndHalf = parser.parse(text = "डेढ़ लीटर kal", buttonPayload = null)
        assertThat(oneAndHalf).isInstanceOf(ParsedInboundIntent.Intent::class.java)
        assertThat((oneAndHalf as ParsedInboundIntent.Intent).qtyMilli).isEqualTo(1500L)

        val twoAndHalf = parser.parse(text = "ढाई लीटर extra", buttonPayload = null)
        assertThat(twoAndHalf).isInstanceOf(ParsedInboundIntent.Intent::class.java)
        assertThat((twoAndHalf as ParsedInboundIntent.Intent).qtyMilli).isEqualTo(2500L)
    }

    @Test
    fun `parses numeric quantities in liters and milliliters`() {
        val res2L = parser.parse(text = "2L", buttonPayload = null)
        assertThat(res2L).isInstanceOf(ParsedInboundIntent.Intent::class.java)
        assertThat((res2L as ParsedInboundIntent.Intent).qtyMilli).isEqualTo(2000L)

        val res1Point5 = parser.parse(text = "1.5 litre", buttonPayload = null)
        assertThat(res1Point5).isInstanceOf(ParsedInboundIntent.Intent::class.java)
        assertThat((res1Point5 as ParsedInboundIntent.Intent).qtyMilli).isEqualTo(1500L)

        val res500ml = parser.parse(text = "500ml extra", buttonPayload = null)
        assertThat(res500ml).isInstanceOf(ParsedInboundIntent.Intent::class.java)
        assertThat((res500ml as ParsedInboundIntent.Intent).qtyMilli).isEqualTo(500L)
    }

    @Test
    fun `returns unparsed for random text`() {
        val res = parser.parse(text = "नमस्ते भैया कैसे हैं", buttonPayload = null)
        assertThat(res).isInstanceOf(ParsedInboundIntent.Unparsed::class.java)
    }
}
