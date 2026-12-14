package com.projectp.tvremote.ui.pairing

/** Length of the hex code the TV shows while pairing. */
const val PAIRING_CODE_LENGTH = 6

/** Keeps only hex digits, upper-cased, at most [PAIRING_CODE_LENGTH] of them. */
fun normalizePairingCode(input: String): String =
    input.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        .uppercase()
        .take(PAIRING_CODE_LENGTH)

private val digitsAndDots = Regex("^[0-9.]+$")
private val ipv4Part = Regex("^[0-9]{1,3}$")
private val hostLabel = Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")

/** True for a dotted IPv4 address or an RFC 1123 host name (surrounding whitespace ignored). */
fun isValidHost(input: String): Boolean {
    val s = input.trim()
    if (s.isEmpty() || s.length > 253) return false
    val parts = s.split('.')
    return if (digitsAndDots.matches(s)) {
        parts.size == 4 && parts.all { ipv4Part.matches(it) && it.toInt() <= 255 }
    } else {
        parts.all { hostLabel.matches(it) }
    }
}
