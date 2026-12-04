package com.example.template.core.util

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EmailValidatorTest {

    @Test
    fun `a plain address is valid`() {
        assertTrue(EmailValidator.validate("user.name+tag@example.co"))
    }

    @Test
    fun `surrounding blanks are ignored`() {
        assertTrue(EmailValidator.validate("  user@example.com  "))
    }

    @Test
    fun `null and blank are invalid`() {
        assertFalse(EmailValidator.validate(null))
        assertFalse(EmailValidator.validate("   "))
    }

    @Test
    fun `a missing or doubled at sign is invalid`() {
        assertFalse(EmailValidator.validate("user.example.com"))
        assertFalse(EmailValidator.validate("@example.com"))
        assertFalse(EmailValidator.validate("a@b@example.com"))
    }

    @Test
    fun `a domain without a dot or with dots at its edges is invalid`() {
        assertFalse(EmailValidator.validate("user@localhost"))
        assertFalse(EmailValidator.validate("user@.example.com"))
        assertFalse(EmailValidator.validate("user@example.com."))
    }

    @Test
    fun `consecutive dots anywhere are invalid`() {
        assertFalse(EmailValidator.validate("user..name@example.com"))
        assertFalse(EmailValidator.validate("user@example..com"))
    }
}
