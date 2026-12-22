package com.pumpset.manager.core

/** Indian mobile number helpers (the app is for Indian pump operators and their customers). */
object Phone {
    /** Digits only, without a leading country code or trunk 0. Returns "" when there is nothing usable. */
    fun digits(raw: String): String {
        var d = raw.filter { it in '0'..'9' }
        if (d.length == 12 && d.startsWith("91")) d = d.substring(2)
        if (d.length == 11 && d.startsWith("0")) d = d.substring(1)
        return d
    }

    /** Null when [raw] is empty (the field is optional) or valid, otherwise a message for the user. */
    fun validate(raw: String): String? {
        if (raw.isBlank()) return null
        val d = digits(raw)
        return if (d.length == 10 && d[0] in '6'..'9') null else "Enter a valid 10-digit mobile number."
    }

    /** Number in international form without "+", as WhatsApp links expect (919876543210). */
    fun international(raw: String): String? {
        val d = digits(raw)
        return if (d.length == 10) "91$d" else null
    }

    /** "98765 43210" for display. */
    fun pretty(raw: String): String {
        val d = digits(raw)
        return if (d.length == 10) d.substring(0, 5) + " " + d.substring(5) else raw
    }
}
