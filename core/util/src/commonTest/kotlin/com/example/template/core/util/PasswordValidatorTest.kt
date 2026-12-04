package com.example.template.core.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PasswordValidatorTest {

    @Test
    fun `a password meeting every rule is valid`() {
        assertNull(PasswordValidator.validate("Secret123"))
    }

    @Test
    fun `length is checked first`() {
        assertEquals(PasswordValidationError.TOO_SHORT, PasswordValidator.validate("Ab1"))
        assertEquals(PasswordValidationError.TOO_SHORT, PasswordValidator.validate(null))
    }

    @Test
    fun `exactly the minimum length passes the length rule`() {
        assertNull(PasswordValidator.validate("Abcdefg1"))
    }

    @Test
    fun `a missing upper-case letter is reported before a missing digit`() {
        assertEquals(PasswordValidationError.MISSING_UPPERCASE, PasswordValidator.validate("abcdefgh"))
    }

    @Test
    fun `a missing digit is reported`() {
        assertEquals(PasswordValidationError.MISSING_DIGIT, PasswordValidator.validate("Abcdefgh"))
    }
}
