import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertNotNull

class HostedPublicRsaKeysTest {
    private val login = "b" + "0".repeat(254) + "1"
    private val js5 = "c" + "0".repeat(254) + "3"

    @Test
    fun absentKeysKeepNativeDefaults() {
        assertNull(HostedPublicRsaKeys.parse(null, null))
    }

    @Test
    fun validPublicKeysPreserveBothDistinctModuli() {
        val keys = assertNotNull(HostedPublicRsaKeys.parse(login, js5))
        assertContentEquals(BigInt(login, 16).toByteArray(), keys.first.toByteArray())
        assertContentEquals(BigInt(js5, 16).toByteArray(), keys.second.toByteArray())
    }

    @Test
    fun invalidOrPartialConfigurationIsRejected() {
        for (value in listOf("x".repeat(256), "0".repeat(256), "2".repeat(256), "1", "a".repeat(1025))) {
            assertFailsWith<IllegalArgumentException> { HostedPublicRsaKeys.parse(value, js5) }
        }
        assertFailsWith<IllegalArgumentException> { HostedPublicRsaKeys.parse(login, null) }
        assertFailsWith<IllegalArgumentException> { HostedPublicRsaKeys.parse(null, js5) }
    }
}
