package `in`.saajhakhata.app.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    private var now = 0L
    private val lock = AppLock { now }

    @Test
    fun `a new start is locked until the vendor unlocks it`() {
        assertFalse(lock.isOpen)
        lock.onReturn()
        assertFalse(lock.isOpen)
        lock.open()
        assertTrue(lock.isOpen)
    }

    @Test
    fun `a short break keeps it open and a long one locks it`() {
        lock.open()
        lock.onLeave()
        now += AppLock.RELOCK_AFTER_MS - 1
        lock.onReturn()
        assertTrue(lock.isOpen)

        lock.onLeave()
        now += AppLock.RELOCK_AFTER_MS
        lock.onReturn()
        assertFalse(lock.isOpen)
    }
}
