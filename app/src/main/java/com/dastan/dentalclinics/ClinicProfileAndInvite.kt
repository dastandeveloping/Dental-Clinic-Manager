package com.dastan.dentalclinics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Holds an incoming invitation token received from a direct `dentalclinics://invite?token=...`
 * deep link or web link so either the Sign-In screen or Team screen can consume it.
 */
internal object PendingInviteBridge {
    private val _token = MutableStateFlow<String?>(null)
    val token: StateFlow<String?> = _token.asStateFlow()

    fun setFromUriOrRaw(raw: String?) {
        val parsed = extractInviteTokenFromInput(raw)
        if (!parsed.isNullOrBlank()) {
            _token.value = parsed
        }
    }

    fun clear() {
        _token.value = null
    }
}

/**
 * Extracts an invitation token from:
 * - direct app link: `dentalclinics://invite?token=ABC`
 * - web portal link: `https://dastandeveloping.github.io/Dental-Clinic-Manager/?invite=ABC`
 * - raw token string: `ABC`
 */
internal fun extractInviteTokenFromInput(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isBlank()) return null

    if (trimmed.contains("?") || trimmed.contains("://")) {
        val query = trimmed.substringAfter("?", "").substringBefore("#")
        if (query.isNotBlank()) {
            query.split("&").forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val key = part.substring(0, eq).trim().lowercase()
                    val value = part.substring(eq + 1).trim()
                    if ((key == "token" || key == "invite") && value.isNotBlank()) {
                        return runCatching {
                            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
                        }.getOrDefault(value).takeIf { it.isNotBlank() }
                    }
                }
            }
        }
        return null
    }

    return trimmed.takeIf { it.length >= 6 && !it.contains(" ") }
}

/**
 * Stores optional dentist profile photos strictly in app-internal storage as compact
 * 256×256 JPEG thumbnails (zero permissions via Android Photo Picker).
 */
internal object DentistAvatarStore {
    private const val DIR_NAME = "dentist_avatars"
    private const val MAX_DIM = 256

    private fun dir(context: Context): File = File(context.applicationContext.filesDir, DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    private fun sanitizeKey(key: String): String =
        key.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }

    private fun avatarFile(context: Context, key: String): File =
        File(dir(context), "${sanitizeKey(key)}.jpg")

    fun saveFromUri(context: Context, key: String, uri: Uri): Boolean {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > MAX_DIM * 2 || bounds.outHeight / sample > MAX_DIM * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return false

            val size = minOf(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)
            val xOffset = (rawBitmap.width - size) / 2
            val yOffset = (rawBitmap.height - size) / 2
            val squared = Bitmap.createBitmap(rawBitmap, xOffset, yOffset, size, size)
            val scaled = if (size > MAX_DIM) {
                Bitmap.createScaledBitmap(squared, MAX_DIM, MAX_DIM, true)
            } else {
                squared
            }
            FileOutputStream(avatarFile(context, key)).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (scaled !== squared) scaled.recycle()
            if (squared !== rawBitmap) squared.recycle()
            rawBitmap.recycle()
            true
        }.getOrDefault(false)
    }

    fun load(context: Context, key: String): Bitmap? {
        val file = avatarFile(context, key)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    fun remove(context: Context, key: String) {
        runCatching { avatarFile(context, key).delete() }
    }
}

/**
 * Local cache for edited dentist profile details so edits appear instantly
 * even when offline or while syncing to Supabase.
 */
internal data class LocalDentistProfileOverride(
    val fullName: String,
    val phone: String,
    val specialty: String
)

internal object LocalDentistProfileCache {
    private const val PREFS = "dentist_profile_cache"

    fun save(context: Context, key: String, fullName: String, phone: String, specialty: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putString("${key}_name", fullName.trim())
            .putString("${key}_phone", phone.trim())
            .putString("${key}_specialty", specialty.trim())
            .apply()
    }

    fun load(context: Context, key: String): LocalDentistProfileOverride? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = prefs.getString("${key}_name", null) ?: return null
        return LocalDentistProfileOverride(
            fullName = name,
            phone = prefs.getString("${key}_phone", "").orEmpty(),
            specialty = prefs.getString("${key}_specialty", "").orEmpty()
        )
    }
}
