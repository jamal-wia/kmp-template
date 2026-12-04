package com.example.template.core.util

/**
 * Validates name fields (first name, last name, middle name) without regular expressions,
 * ensuring Kotlin Multiplatform compatibility.
 *
 * Allowed characters:
 * - Any Unicode letter (`Char.isLetter`) — covers Latin, Arabic, Cyrillic, etc.
 * - Space — for compound names ("Jean Paul", "Al Rashid").
 * - Hyphen `-` — for hyphenated names ("Mary-Jane", "Al-Rashid").
 * - Apostrophe `'` — for names like "O'Brien".
 *
 * Digits and special characters (@, #, $, %, digits, etc.) are not allowed.
 */
object NameValidator {

    /**
     * Returns `true` if [name] contains at least one character that is not
     * a valid name character. Use this to trigger the "invalid" error in real time.
     */
    fun hasInvalidChars(name: String): Boolean = name.any { !isValidChar(it) }

    private fun isValidChar(c: Char): Boolean =
        c.isLetter() || c == ' ' || c == '-' || c == '\''
}
