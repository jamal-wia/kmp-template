package com.example.template.core.util

/**
 * The specific reason a password failed validation.
 *
 * Surfaced to the user so they understand exactly which requirement is missing,
 * mirroring the precise-feedback approach used around [EmailValidator].
 */
enum class PasswordValidationError {
    /** Shorter than [PasswordValidator.MIN_LENGTH] characters. */
    TOO_SHORT,

    /** Contains no uppercase letter. */
    MISSING_UPPERCASE,

    /** Contains no digit. */
    MISSING_DIGIT,
}

/**
 * Validates passwords using manual character checks (regex-free, KMP-compatible),
 * in the same spirit as [EmailValidator].
 *
 * Unlike the email validator it does not return a plain `Boolean`: it returns the
 * first unmet requirement as a [PasswordValidationError] (or `null` when the
 * password is valid) so the UI can tell the user precisely what is missing.
 *
 * Validation rules (checked in order, the first failure is reported):
 * - At least [MIN_LENGTH] characters long.
 * - At least one uppercase letter.
 * - At least one digit.
 *
 * These rules are only meant to be enforced in builds without developer tooling — a
 * developer build skips them for development convenience, so the caller decides whether
 * to invoke this validator.
 */
object PasswordValidator {

    /** Minimum number of characters a valid password must contain. */
    const val MIN_LENGTH = 8

    /**
     * Validates the given [password] against the password requirements.
     *
     * @param password The password to validate. May be null.
     * @return the first unmet requirement as a [PasswordValidationError],
     *   or `null` if the password satisfies every rule.
     */
    fun validate(password: String?): PasswordValidationError? {
        val value: String = password.orEmpty()

        // Must be at least MIN_LENGTH characters long
        if (value.length < MIN_LENGTH) return PasswordValidationError.TOO_SHORT

        // Must contain at least one uppercase letter
        if (value.none { symbol: Char -> symbol.isUpperCase() }) {
            return PasswordValidationError.MISSING_UPPERCASE
        }

        // Must contain at least one digit
        if (value.none { symbol: Char -> symbol.isDigit() }) {
            return PasswordValidationError.MISSING_DIGIT
        }

        return null
    }
}
