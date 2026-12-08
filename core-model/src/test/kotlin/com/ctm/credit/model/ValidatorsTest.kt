package com.ctm.credit.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ValidatorsTest {
    @Test
    fun `imei check`() {
        assertTrue(Imei.isValid("490154203237518"))
        assertFalse(Imei.isValid("490154203237519")) // wrong check digit
        assertFalse(Imei.isValid("49015420323751")) // 14 digits
        assertFalse(Imei.isValid("4901542032375180")) // 16 digits
        assertFalse(Imei.isValid("49015420323751A"))
        assertFalse(Imei.isValid(null))
    }

    @Test
    fun `congo phone numbers`() {
        assertTrue(CongoPhone.isValid("+243810000001"))
        assertFalse(CongoPhone.isValid("0810000001"))
        assertFalse(CongoPhone.isValid("+24381000000")) // too short
        assertFalse(CongoPhone.isValid("+2438100000012")) // too long
        assertFalse(CongoPhone.isValid(null))
    }

    @Test
    fun `congo phone normalization accepts +243, 08, 09, 243 and 00243`() {
        assertEquals("+243812345678", CongoPhone.normalizeDrcInput("+243 81 234 56 78"))
        assertEquals("+243812345678", CongoPhone.normalizeDrcInput("081-234-5678"))
        assertEquals("+243991234567", CongoPhone.normalizeDrcInput("099 123 4567"))
        assertEquals("+243850000001", CongoPhone.normalizeDrcInput("243850000001"))
        assertEquals("+243970000002", CongoPhone.normalizeDrcInput("00243970000002"))
        assertNull(CongoPhone.normalizeDrcInput("0712345678"))
        assertNull(CongoPhone.normalizeDrcInput("081234567"))
        assertNull(CongoPhone.normalizeDrcInput("08123456789"))
        assertNull(CongoPhone.normalizeDrcInput("   "))
        assertNull(CongoPhone.normalizeDrcInput(null))
        assertTrue(CongoPhone.isValidDrcMobile("+243991234567"))
        assertFalse(CongoPhone.isValidDrcMobile("+243712345678"))
    }
}
