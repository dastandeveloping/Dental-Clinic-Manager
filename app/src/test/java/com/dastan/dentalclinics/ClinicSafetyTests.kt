package com.dastan.dentalclinics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClinicSafetyTests {

    @Test
    fun invoiceLineNet_handlesNonePercentFixedAndClamping() {
        val noneItem = InvoiceLineItem(
            invoiceId = 1,
            serviceName = "Cleaning",
            serviceDate = "2026-01-10",
            status = "Completed",
            price = "100",
            currency = "USD",
            discountType = "NONE",
            discountValue = "20"
        )
        assertEquals(100.0, invoiceLineNet(noneItem), 0.001)

        val percentItem = noneItem.copy(discountType = "PERCENT", discountValue = "25")
        assertEquals(75.0, invoiceLineNet(percentItem), 0.001)

        val overPercentItem = noneItem.copy(discountType = "PERCENT", discountValue = "150")
        assertEquals(0.0, invoiceLineNet(overPercentItem), 0.001)

        val fixedItem = noneItem.copy(discountType = "FIXED", discountValue = "35")
        assertEquals(65.0, invoiceLineNet(fixedItem), 0.001)

        val overFixedItem = noneItem.copy(discountType = "FIXED", discountValue = "500")
        assertEquals(0.0, invoiceLineNet(overFixedItem), 0.001)

        val invalidPriceItem = noneItem.copy(price = "-50", discountType = "NONE", discountValue = "0")
        assertEquals(0.0, invoiceLineNet(invalidPriceItem), 0.001)

        val nonNumericItem = noneItem.copy(price = "abc", discountType = "PERCENT", discountValue = "xyz")
        assertEquals(0.0, invoiceLineNet(nonNumericItem), 0.001)
    }

    @Test
    fun invoiceTotalsByCurrency_handlesMultiCurrencyAndInvoiceDiscounts() {
        val items = listOf(
            InvoiceLineItem(
                invoiceId = 7,
                serviceName = "Crown",
                serviceDate = "2026-02-01",
                status = "Planned",
                price = "200",
                currency = "usd",
                discountType = "FIXED",
                discountValue = "20"
            ),
            InvoiceLineItem(
                invoiceId = 7,
                serviceName = "X-Ray",
                serviceDate = "2026-02-01",
                status = "Completed",
                price = "25000",
                currency = "IQD"
            ),
            InvoiceLineItem(
                invoiceId = 8,
                serviceName = "Other Invoice",
                serviceDate = "2026-02-01",
                status = "Completed",
                price = "999",
                currency = "USD"
            )
        )
        val discounts = listOf(
            InvoiceCurrencyDiscount(invoiceId = 7, currency = "USD", discountType = "PERCENT", discountValue = "10"),
            InvoiceCurrencyDiscount(invoiceId = 7, currency = "IQD", discountType = "FIXED", discountValue = "5000")
        )

        val totals = invoiceTotalsByCurrency(7, items, discounts)
        assertEquals(2, totals.size)
        assertEquals(162.0, totals["USD"] ?: -1.0, 0.001)
        assertEquals(20000.0, totals["IQD"] ?: -1.0, 0.001)
    }

    @Test
    fun invoiceBalancesByCurrency_handlesUnpaidPartialFullAndOverpayment() {
        val totals = mapOf("USD" to 150.0, "IQD" to 50000.0)
        val payments = listOf(
            Payment(invoiceId = 3, patientName = "Sara", amount = "50", currency = "USD", date = "2026-02-01"),
            Payment(invoiceId = 3, patientName = "Sara", amount = "60000", currency = "iqd", date = "2026-02-02"),
            Payment(invoiceId = 9, patientName = "Other", amount = "150", currency = "USD", date = "2026-02-02")
        )

        val balances = invoiceBalancesByCurrency(3, totals, payments)
        assertEquals(100.0, balances["USD"] ?: -1.0, 0.001)
        assertEquals(0.0, balances["IQD"] ?: -1.0, 0.001)

        val unpaid = invoiceBalancesByCurrency(3, totals, emptyList())
        assertEquals(150.0, unpaid["USD"] ?: -1.0, 0.001)
        assertEquals(50000.0, unpaid["IQD"] ?: -1.0, 0.001)
    }

    @Test
    fun generatePatientCode_startsAtA001SkipsExistingAndRollsOver() {
        assertEquals("A001", generatePatientCode(emptySet()))
        assertEquals("A003", generatePatientCode(setOf("A001", "A002")))
        val fullA = (1..999).map { "A${it.toString().padStart(3, '0')}" }.toSet()
        assertEquals("B001", generatePatientCode(fullA))
    }

    @Test
    fun calculateAge_isDeterministicAndHandlesInvalidDates() {
        assertEquals("26", calculateAge("2000-01-15", referenceYear = 2026, referenceDayOfYear = 100))
        assertEquals("25", calculateAge("2000-06-15", referenceYear = 2026, referenceDayOfYear = 100))
        assertEquals("0", calculateAge("2028-01-01", referenceYear = 2026, referenceDayOfYear = 100))
        assertEquals("", calculateAge(""))
        assertEquals("", calculateAge("2000-13-45"))
        assertEquals("", calculateAge("not-a-date"))
    }

    @Test
    fun toIraqiWhatsAppNumber_normalizesCommonFormats() {
        assertEquals("9647501234567", toIraqiWhatsAppNumber("07501234567"))
        assertEquals("9647701234567", toIraqiWhatsAppNumber("+964 770 123 4567"))
        assertEquals("9647801234567", toIraqiWhatsAppNumber("009647801234567"))
        assertEquals("9647509876543", toIraqiWhatsAppNumber("750-987-6543"))
        assertEquals("9647501112233", toIraqiWhatsAppNumber("9647501112233"))
        assertEquals("", toIraqiWhatsAppNumber("   "))
    }

    @Test
    fun cloudSyncHelpers_normalizeGendersDatesTimesAndStatuses() {
        assertEquals("MALE", DentalClinicsCloudSync.normalizeGenderForCloud("Male"))
        assertEquals("MALE", DentalClinicsCloudSync.normalizeGenderForCloud("m"))
        assertEquals("FEMALE", DentalClinicsCloudSync.normalizeGenderForCloud("female"))
        assertEquals("OTHER", DentalClinicsCloudSync.normalizeGenderForCloud("Other"))
        assertEquals("", DentalClinicsCloudSync.normalizeGenderForCloud("unknown"))

        assertEquals("Male", DentalClinicsCloudSync.formatGenderForLocal("MALE"))
        assertEquals("Female", DentalClinicsCloudSync.formatGenderForLocal("FEMALE"))
        assertEquals("Other", DentalClinicsCloudSync.formatGenderForLocal("OTHER"))
        assertEquals("", DentalClinicsCloudSync.formatGenderForLocal(""))

        assertEquals("2026-03-14", DentalClinicsCloudSync.normalizeIsoDateOrNull(" 2026-03-14 "))
        assertNull(DentalClinicsCloudSync.normalizeIsoDateOrNull("14/03/2026"))
        assertNull(DentalClinicsCloudSync.normalizeIsoDateOrNull(""))

        assertEquals("2026-04-20T09:30:00Z", DentalClinicsCloudSync.localDateTimeToIso("2026-04-20", "9:30"))
        assertEquals("2026-04-20T14:45:00Z", DentalClinicsCloudSync.localDateTimeToIso("2026-04-20", "14:45"))
        assertEquals("2026-04-20T09:00:00Z", DentalClinicsCloudSync.localDateTimeToIso("2026-04-20", "bad"))
        assertEquals("2026-04-20" to "14:45", DentalClinicsCloudSync.isoToLocalDateAndTime("2026-04-20T14:45:00Z"))
        assertEquals("2026-04-20" to "09:00", DentalClinicsCloudSync.isoToLocalDateAndTime("2026-04-20"))

        assertEquals("CONFIRMED", DentalClinicsCloudSync.normalizeAppointmentStatusForCloud("confirmed"))
        assertEquals("COMPLETED", DentalClinicsCloudSync.normalizeAppointmentStatusForCloud("Done"))
        assertEquals("CANCELLED", DentalClinicsCloudSync.normalizeAppointmentStatusForCloud("Canceled"))
        assertEquals("NO_SHOW", DentalClinicsCloudSync.normalizeAppointmentStatusForCloud("No Show"))
        assertEquals("SCHEDULED", DentalClinicsCloudSync.normalizeAppointmentStatusForCloud("pending"))
    }

    @Test
    fun extractInviteTokenFromInput_handlesAppLinksWebLinksAndRawTokens() {
        assertEquals(
            "INV_TOKEN_123",
            extractInviteTokenFromInput("dentalclinics://invite?token=INV_TOKEN_123")
        )
        assertEquals(
            "WEB_TOKEN_456",
            extractInviteTokenFromInput("https://dastandeveloping.github.io/Dental-Clinic-Manager/?invite=WEB_TOKEN_456")
        )
        assertEquals("RAWTOKEN99", extractInviteTokenFromInput("  RAWTOKEN99  "))
        assertNull(extractInviteTokenFromInput(""))
        assertNull(extractInviteTokenFromInput("abc"))
        assertNull(extractInviteTokenFromInput("https://example.com/?other=123"))
    }

    @Test
    fun formatToothNumber_convertsFdiUniversalAndPalmerAccurately() {
        // Permanent
        assertEquals("11", formatToothNumber("11", ToothNumberingSystem.FDI))
        assertEquals("8", formatToothNumber("11", ToothNumberingSystem.UNIVERSAL))
        assertEquals("1┘", formatToothNumber("11", ToothNumberingSystem.PALMER))

        assertEquals("1", formatToothNumber("18", ToothNumberingSystem.UNIVERSAL))
        assertEquals("16", formatToothNumber("28", ToothNumberingSystem.UNIVERSAL))
        assertEquals("└8", formatToothNumber("28", ToothNumberingSystem.PALMER))

        assertEquals("17", formatToothNumber("38", ToothNumberingSystem.UNIVERSAL))
        assertEquals("┌8", formatToothNumber("38", ToothNumberingSystem.PALMER))
        assertEquals("32", formatToothNumber("48", ToothNumberingSystem.UNIVERSAL))
        assertEquals("8┐", formatToothNumber("48", ToothNumberingSystem.PALMER))

        // Primary
        assertEquals("A", formatToothNumber("55", ToothNumberingSystem.UNIVERSAL))
        assertEquals("E┘", formatToothNumber("55", ToothNumberingSystem.PALMER))
        assertEquals("J", formatToothNumber("65", ToothNumberingSystem.UNIVERSAL))
        assertEquals("└E", formatToothNumber("65", ToothNumberingSystem.PALMER))
        assertEquals("K", formatToothNumber("75", ToothNumberingSystem.UNIVERSAL))
        assertEquals("T", formatToothNumber("85", ToothNumberingSystem.UNIVERSAL))
    }

    @Test
    fun clinicProvisioning_supportsDefaultTrialCustomDurationUnlimitedAndRetainsExpiredData() {
        val now = 1_700_000_000_000L

        // Owner-created default 14-day trial
        val ownerTrial = buildClinicAccessMetadata("c1", ClinicPlanMode.TRIAL_14_DAYS, nowMillis = now)
        assertEquals("TRIALING", ownerTrial.serverStatus)
        assertEquals("OWNER", ownerTrial.createdBy)
        assertEquals(now + 14L * DAY_IN_MILLIS, ownerTrial.expiresAtMillis)
        assertEquals(EffectiveClinicAccess.TRIALING, computeEffectiveAccess(ownerTrial, now))
        assertEquals(14, computeRemainingDays(ownerTrial, now))
        assertEquals(false, isAccessReadOnly(computeEffectiveAccess(ownerTrial, now)))

        // Customer-created 14-day trial
        val customerTrial = buildCustomerTrialMetadata("c2", nowMillis = now)
        assertEquals("CUSTOMER", customerTrial.createdBy)
        assertEquals(ClinicPlanMode.TRIAL_14_DAYS, customerTrial.planMode)
        assertEquals(now + 14L * DAY_IN_MILLIS, customerTrial.expiresAtMillis)

        // Special clinic: custom duration (clamped 1..3650)
        val custom90 = buildClinicAccessMetadata("c3", ClinicPlanMode.CUSTOM_DAYS, customDays = 90, nowMillis = now)
        assertEquals("ACTIVE", custom90.serverStatus)
        assertEquals(now + 90L * DAY_IN_MILLIS, custom90.expiresAtMillis)
        assertEquals(EffectiveClinicAccess.ACTIVE, computeEffectiveAccess(custom90, now + 10L * DAY_IN_MILLIS))
        assertEquals(80, computeRemainingDays(custom90, now + 10L * DAY_IN_MILLIS))

        val clamped = buildClinicAccessMetadata("c4", ClinicPlanMode.CUSTOM_DAYS, customDays = 0, nowMillis = now)
        assertEquals(now + 1L * DAY_IN_MILLIS, clamped.expiresAtMillis)

        // Special clinic: unlimited access
        val unlimited = buildClinicAccessMetadata("c5", ClinicPlanMode.UNLIMITED, nowMillis = now)
        assertEquals(true, unlimited.isUnlimited)
        assertNull(unlimited.expiresAtMillis)
        assertNull(computeRemainingDays(unlimited, now))
        assertEquals(EffectiveClinicAccess.UNLIMITED, computeEffectiveAccess(unlimited, now + 5000L * DAY_IN_MILLIS))
        assertEquals(false, isAccessReadOnly(computeEffectiveAccess(unlimited, now)))

        // Expired clinics enter read-only mode AND ALWAYS retain their data
        val expiredAccess = computeEffectiveAccess(ownerTrial, now + 15L * DAY_IN_MILLIS)
        assertEquals(EffectiveClinicAccess.EXPIRED_READ_ONLY, expiredAccess)
        assertEquals(true, isAccessReadOnly(expiredAccess))
        assertEquals(true, shouldRetainClinicData(expiredAccess))
        assertEquals(0, computeRemainingDays(ownerTrial, now + 15L * DAY_IN_MILLIS))

        val suspendedAccess = computeEffectiveAccess(ownerTrial.copy(serverStatus = "SUSPENDED"), now)
        assertEquals(EffectiveClinicAccess.SUSPENDED_READ_ONLY, suspendedAccess)
        assertEquals(true, shouldRetainClinicData(suspendedAccess))

        // ISO timestamp parsing round-trip
        val iso = millisToIsoUtc(now)
        assertEquals(now, parseIsoToMillis(iso))
        assertNull(parseIsoToMillis("null"))
        assertNull(parseIsoToMillis(""))
    }

    @Test
    fun dentistSeats_andExtraFeeRules_enforceLimitsAndSingleClinicForCustomers() {
        assertEquals(true, canCreateMultipleClinics(isOwner = true))
        assertEquals(false, canCreateMultipleClinics(isOwner = false))

        assertEquals(1, totalDentistSeats(includedSeats = 1, extraSeats = 0))
        assertEquals(4, totalDentistSeats(includedSeats = 1, extraSeats = 3))
        assertEquals(1, totalDentistSeats(includedSeats = 0, extraSeats = -5))

        assertEquals(true, canAddDentistSeat(activeMemberCount = 0, maxDentistSeats = 1, isOwner = false))
        assertEquals(false, canAddDentistSeat(activeMemberCount = 1, maxDentistSeats = 1, isOwner = false))
        assertEquals(true, canAddDentistSeat(activeMemberCount = 2, maxDentistSeats = 4, isOwner = false))
        assertEquals(false, canAddDentistSeat(activeMemberCount = 4, maxDentistSeats = 4, isOwner = false))
        // Platform Owner can always manage/add seats
        assertEquals(true, canAddDentistSeat(activeMemberCount = 10, maxDentistSeats = 1, isOwner = true))

        assertEquals("25 USD", formatExtraSeatFee("25", "usd"))
        assertEquals("35000 IQD", formatExtraSeatFee(" 35000 ", "IQD"))
        assertEquals("", formatExtraSeatFee("", "USD"))

        val meta = buildClinicAccessMetadata(
            clinicId = "c_seats",
            planMode = ClinicPlanMode.CUSTOM_DAYS,
            customDays = 30,
            includedDentistSeats = 1,
            extraDentistSeats = 2,
            extraSeatFeeAmount = "25",
            extraSeatFeeCurrency = "USD"
        )
        assertEquals(3, meta.maxDentistSeats)
        assertEquals("25", meta.extraSeatFeeAmount)
        assertEquals("USD", meta.extraSeatFeeCurrency)
    }
}
