package com.dastan.dentalclinics

import org.junit.Assert.assertEquals
import org.junit.Test

class ClinicAccessPolicyTests {
    private val now = 1_798_000_000L

    @Test
    fun platformOwnerUnlimitedAccessNeverExpires() {
        assertEquals(
            "ACTIVE",
            effectiveClinicSubscriptionStatus(
                accessType = "OWNER_UNLIMITED",
                storedStatus = "READ_ONLY",
                trialEndsAt = "2020-01-01T00:00:00Z",
                accessEndsAt = null,
                nowEpochSeconds = now
            )
        )
    }

    @Test
    fun customAccessRemainsActiveUntilItsExpiry() {
        assertEquals(
            "ACTIVE",
            effectiveClinicSubscriptionStatus(
                accessType = "OWNER_CUSTOM",
                storedStatus = "ACTIVE",
                trialEndsAt = null,
                accessEndsAt = "2030-01-01T00:00:00Z",
                nowEpochSeconds = 1_700_000_000L
            )
        )
        assertEquals(
            "READ_ONLY",
            effectiveClinicSubscriptionStatus(
                accessType = "OWNER_CUSTOM",
                storedStatus = "ACTIVE",
                trialEndsAt = null,
                accessEndsAt = "2020-01-01T00:00:00Z",
                nowEpochSeconds = now
            )
        )
    }

    @Test
    fun standardTrialIsFourteenDayWindowAndThenReadOnly() {
        assertEquals(
            "TRIALING",
            effectiveClinicSubscriptionStatus(
                accessType = "STANDARD_TRIAL",
                storedStatus = "TRIALING",
                trialEndsAt = "2030-01-01T00:00:00Z",
                accessEndsAt = null,
                nowEpochSeconds = 1_700_000_000L
            )
        )
        assertEquals(
            "READ_ONLY",
            effectiveClinicSubscriptionStatus(
                accessType = "STANDARD_TRIAL",
                storedStatus = "TRIALING",
                trialEndsAt = "2020-01-01T00:00:00Z",
                accessEndsAt = null,
                nowEpochSeconds = now
            )
        )
    }

    @Test
    fun paidAndSuspendedStatusesArePreserved() {
        assertEquals(
            "ACTIVE",
            effectiveClinicSubscriptionStatus("PAID", "ACTIVE", null, null, now)
        )
        assertEquals(
            "SUSPENDED",
            effectiveClinicSubscriptionStatus("PAID", "SUSPENDED", null, null, now)
        )
    }
}
