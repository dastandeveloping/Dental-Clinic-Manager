package com.dastan.dentalclinics

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneLoginNormalizationTests {
    @Test
    fun normalizesIraqiMobileNumbersForPhonePasswordLogin() {
        assertEquals("+9647701234567", normalizePhoneForAuth("0770 123 4567"))
        assertEquals("+9647701234567", normalizePhoneForAuth("9647701234567"))
        assertEquals("+9647701234567", normalizePhoneForAuth("009647701234567"))
        assertEquals("+9647701234567", normalizePhoneForAuth("+9647701234567"))
    }

    @Test
    fun keepsInternationalE164Numbers() {
        assertEquals("+447911123456", normalizePhoneForAuth("+44 7911 123456"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNumbersWithoutRecognizedCountryPrefix() {
        normalizePhoneForAuth("7701234567")
    }
}
