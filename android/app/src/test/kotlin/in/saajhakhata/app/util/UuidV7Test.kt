package `in`.saajhakhata.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class UuidV7Test {

    @Test
    fun testGeneratesValidUuidV7() {
        val id = UuidV7.newId()
        assertEquals(7, id.version())
        assertEquals(2, id.variant())
        assertTrue(UuidV7.isVersion7(id))
    }

    @Test
    fun testMonotonicTimeOrdering() {
        val id1 = UuidV7.newId()
        val id2 = UuidV7.newId()
        val id3 = UuidV7.newId()

        assertTrue(id1 < id2)
        assertTrue(id2 < id3)
    }

    @Test
    fun testExtractTimestamp() {
        val before = System.currentTimeMillis()
        val id = UuidV7.newId()
        val after = System.currentTimeMillis()

        val extracted = UuidV7.extractTimestamp(id)
        assertTrue(extracted in before..after)
    }

    @Test
    fun testVersionValidation() {
        val v4 = UUID.randomUUID()
        val v7 = UuidV7.newId()

        assertEquals(4, v4.version())
        assertTrue(!UuidV7.isVersion7(v4))
        assertTrue(UuidV7.isVersion7(v7))
    }
}
