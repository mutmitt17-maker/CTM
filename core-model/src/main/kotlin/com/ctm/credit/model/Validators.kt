package com.ctm.credit.model

/** IMEI check identical to the server function is_valid_imei(): 15 digits and a Luhn check digit. */
object Imei {
    fun isValid(value: String?): Boolean {
        if (value == null || value.length != 15 || !value.all { it in '0'..'9' }) return false
        var sum = 0
        for (i in 1..15) {
            var d = value[i - 1] - '0'
            if (i % 2 == 0) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        return sum % 10 == 0
    }
}

/**
 * Democratic Republic of the Congo mobile numbers.
 *
 * - [isValid] validates the canonical international server format `+243XXXXXXXXX`.
 * - [normalizeDrcInput] converts common user inputs (`+243...`, `243...`, `00243...`, `08...`, `09...`,
 *   with spaces/dashes/dots/parentheses) into canonical `+243XXXXXXXXX`, or returns null if invalid.
 */
object CongoPhone {
    private val wirePattern = Regex("^\\+243[0-9]{9}$")
    private val drcMobileWirePattern = Regex("^\\+243[89][0-9]{8}$")
    private val localMobilePattern = Regex("^0([89][0-9]{8})$")
    private val raw243Pattern = Regex("^243([0-9]{9})$")
    private val idd243Pattern = Regex("^00243([0-9]{9})$")

    fun isValid(value: String?): Boolean = value != null && wirePattern.matches(value)

    fun isValidDrcMobile(value: String?): Boolean = value != null && drcMobileWirePattern.matches(value)

    fun normalizeDrcInput(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace(Regex("[\\s\\-.()]+"), "")
        val normalized = when {
            wirePattern.matches(cleaned) -> cleaned
            localMobilePattern.matches(cleaned) -> "+243${localMobilePattern.matchEntire(cleaned)!!.groupValues[1]}"
            raw243Pattern.matches(cleaned) -> "+$cleaned"
            idd243Pattern.matches(cleaned) -> "+243${idd243Pattern.matchEntire(cleaned)!!.groupValues[1]}"
            else -> return null
        }
        return normalized.takeIf { isValid(it) }
    }
}
