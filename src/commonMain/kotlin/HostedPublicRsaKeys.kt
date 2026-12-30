/**
 * Public keys supplied by the hosted browser page, never by a URL switch.
 * Both are optional together; omitting them preserves the stock server defaults.
 */
internal object HostedPublicRsaKeys {
    fun parse(login: String?, js5: String?): Pair<BigInt, BigInt>? {
        if (login == null && js5 == null) return null
        require(login != null && js5 != null) { "Both hosted public RSA moduli are required" }
        return parseModulus(login) to parseModulus(js5)
    }

    private fun parseModulus(value: String): BigInt {
        require(value.length in 128..1024 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            "Invalid hosted public RSA modulus"
        }
        require(value.any { it != '0' } && value.last().digitToInt(16) % 2 != 0) {
            "Invalid hosted public RSA modulus"
        }
        return BigInt(value, 16)
    }
}
