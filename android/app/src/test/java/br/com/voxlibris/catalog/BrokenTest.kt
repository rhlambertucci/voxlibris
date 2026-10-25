package br.com.voxlibris.catalog

import org.junit.Assert.fail
import org.junit.Test

/** Disposable check for issue #50: the Android CI must reject a failing test. */
class BrokenTest {
    @Test
    fun deliberatelyFails() {
        fail("issue #50 negative check")
    }
}
