package com.dastan.dentalclinicmanager

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal data class ClinicAccount(
    val id: String,
    val fullName: String,
    val email: String,
    val phone: String,
    val specialty: String,
    val role: String,
    val active: Boolean
)

private const val ACCOUNT_LIST_KEY = "clinic_accounts_v1"

private fun readClinicAccounts(prefs: SharedPreferences): List<ClinicAccount> {
    val array = runCatching { JSONArray(prefs.getString(ACCOUNT_LIST_KEY, "[]")) }.getOrDefault(JSONArray())
    return buildList {
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            add(ClinicAccount(
                id = item.optString("id"),
                fullName = item.optString("fullName"),
                email = item.optString("email"),
                phone = item.optString("phone"),
                specialty = item.optString("specialty"),
                role = if (item.optString("role", "DENTIST") == "SUPER_ADMIN") "MANAGER" else item.optString("role", "DENTIST"),
                active = item.optBoolean("active", true)
            ))
        }
    }
}

private fun writeClinicAccounts(prefs: SharedPreferences, accounts: List<ClinicAccount>) {
    val array = JSONArray()
    accounts.forEach { account ->
        array.put(JSONObject().apply {
            put("id", account.id)
            put("fullName", account.fullName)
            put("email", account.email)
            put("phone", account.phone)
            put("specialty", account.specialty)
            put("role", account.role)
            put("active", account.active)
        })
    }
    prefs.edit().putString(ACCOUNT_LIST_KEY, array.toString()).apply()
}

@Composable
internal fun ClinicSetupPage(
    prefs: SharedPreferences,
    onComplete: () -> Unit
) {
    var clinicName by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("General Dentistry") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(L("Welcome to DentalClinics"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(L("Set up your clinic. The first account becomes its Manager."))
        OutlinedTextField(clinicName, { clinicName = it }, label = { Text(L("Clinic name")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        HorizontalDivider()
        Text(L("Manager profile"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(ownerName, { ownerName = it }, label = { Text(L("Full name")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(email, { email = it }, label = { Text(L("Email address")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(phone, { phone = it }, label = { Text(L("Phone number")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(specialty, { specialty = it }, label = { Text(L("Professional title / specialty")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Text(L("This first setup stores a local profile only. Secure sign-in and multi-device cloud accounts will be connected in the authentication milestone."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let { Text(L(it), color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                if (clinicName.isBlank() || ownerName.isBlank() || email.isBlank()) {
                    error = "Clinic name, full name and email are required."
                } else {
                    val owner = ClinicAccount(UUID.randomUUID().toString(), ownerName.trim(), email.trim(), phone.trim(), specialty.trim(), "MANAGER", true)
                    prefs.edit()
                        .putString("clinic_name", clinicName.trim())
                        .putBoolean("clinic_setup_complete", true)
                        .apply()
                    writeClinicAccounts(prefs, listOf(owner))
                    onComplete()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(L("Create clinic and Manager")) }
    }
}

@Composable
internal fun ClinicAccountsPage(prefs: SharedPreferences) {
    var accounts by remember { mutableStateOf(readClinicAccounts(prefs)) }
    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("") }
    val clinicName = prefs.getString("clinic_name", "My Clinic") ?: "My Clinic"

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(L("Clinic accounts"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(clinicName, style = MaterialTheme.typography.titleMedium)
        Text(L("The Manager has full clinic access. Dentist accounts are individual profiles; secure authentication and server-side permissions are part of the cloud milestone."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        accounts.forEach { account ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(account.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(L(if (account.role == "MANAGER") "Manager" else "Dentist"))
                    if (account.email.isNotBlank()) Text(account.email)
                    if (account.phone.isNotBlank()) Text(account.phone)
                    if (account.specialty.isNotBlank()) Text(account.specialty)
                    Text(L(if (account.active) "Active profile" else "Inactive profile"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (account.role != "MANAGER") {
                        TextButton(onClick = {
                            accounts = accounts.map { if (it.id == account.id) it.copy(active = !it.active) else it }
                            writeClinicAccounts(prefs, accounts)
                        }) { Text(L(if (account.active) "Deactivate profile" else "Activate profile")) }
                    }
                }
            }
        }
        OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) { Text(L("Add dentist account")) }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(L("New dentist profile")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(L("Full name")) }, singleLine = true)
                    OutlinedTextField(email, { email = it }, label = { Text(L("Email")) }, singleLine = true)
                    OutlinedTextField(phone, { phone = it }, label = { Text(L("Phone")) }, singleLine = true)
                    OutlinedTextField(specialty, { specialty = it }, label = { Text(L("Specialty")) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank() && email.isNotBlank()) {
                        accounts = accounts + ClinicAccount(UUID.randomUUID().toString(), name.trim(), email.trim(), phone.trim(), specialty.trim(), "DENTIST", true)
                        writeClinicAccounts(prefs, accounts)
                        name = ""; email = ""; phone = ""; specialty = ""; showAdd = false
                    }
                }) { Text(L("Save profile")) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text(L("Cancel")) } }
        )
    }
}
