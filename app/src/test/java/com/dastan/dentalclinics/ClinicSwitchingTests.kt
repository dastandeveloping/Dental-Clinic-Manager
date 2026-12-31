package com.dastan.dentalclinics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ClinicSwitchingTests {
    @Test
    fun selectedClinicIsResolvedInsteadOfFallingBackToFirst() {
        val first = AuthorizedClinic(id = "clinic-a", name = "Clinic A", role = "OWNER")
        val second = AuthorizedClinic(id = "clinic-b", name = "Clinic B", role = "OWNER")
        val session = SupabaseSession(
            accessToken = "access",
            refreshToken = "refresh",
            userId = "user",
            email = "owner@example.com",
            isOwner = true,
            activeClinicId = "clinic-b",
            clinics = listOf(first, second),
            expiresAtSeconds = Long.MAX_VALUE
        )

        assertEquals("clinic-b", session.activeClinic?.id)
    }

    @Test
    fun differentClinicsUseDifferentLocalDatabases() {
        val clinicA = ClinicDatabase.databaseNameForClinic("clinic-a")
        val clinicB = ClinicDatabase.databaseNameForClinic("clinic-b")

        assertNotEquals(clinicA, clinicB)
        assertEquals("dental_clinics_clinic-a.db", clinicA)
        assertEquals("dental_clinics_clinic-b.db", clinicB)
    }

    @Test
    fun blankClinicKeepsLegacyDatabaseName() {
        assertEquals("dental_clinics.db", ClinicDatabase.databaseNameForClinic(null))
        assertEquals("dental_clinics.db", ClinicDatabase.databaseNameForClinic("  "))
    }
}
