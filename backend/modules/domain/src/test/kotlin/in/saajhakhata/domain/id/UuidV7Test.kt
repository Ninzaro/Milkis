package `in`.saajhakhata.domain.id

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class UuidV7Test {

    @Test
    fun `generates valid UUIDv7 format with correct version and variant`() {
        val now = System.currentTimeMillis()
        val id = UuidV7.newId(now)

        assertThat(id.version()).isEqualTo(7)
        assertThat(id.variant()).isEqualTo(2)
        assertThat(UuidV7.isVersion7(id)).isTrue()
        assertThat(UuidV7.extractTimestamp(id)).isEqualTo(now)
    }

    @Test
    fun `generated IDs are strictly monotonically increasing in time-order`() {
        val count = 1000
        val ids = List(count) { UuidV7.newId() }

        for (i in 0 until count - 1) {
            val first = ids[i]
            val second = ids[i + 1]
            assertThat(first).isLessThan(second)
        }
    }

    @Test
    fun `concurrent generation across threads produces no collisions`() {
        val threadCount = 8
        val idsPerThread = 500
        val executor = Executors.newFixedThreadPool(threadCount)
        val generatedSet = ConcurrentHashMap.newKeySet<java.util.UUID>()

        for (t in 0 until threadCount) {
            executor.submit {
                repeat(idsPerThread) {
                    val id = UuidV7.newId()
                    assertThat(UuidV7.isVersion7(id)).isTrue()
                    generatedSet.add(id)
                }
            }
        }

        executor.shutdown()
        val finished = executor.awaitTermination(5, TimeUnit.SECONDS)
        assertThat(finished).isTrue()
        assertThat(generatedSet.size).isEqualTo(threadCount * idsPerThread)
    }
}
