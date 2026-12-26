package com.dastan.dentalclinics

internal object SupabaseConfig {
    val URL: String
        get() = BuildConfig.SUPABASE_URL.trim()

    val PUBLISHABLE_KEY: String
        get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()

    val isConfigured: Boolean
        get() = URL.startsWith("https://") &&
            PUBLISHABLE_KEY.isNotBlank() &&
            !PUBLISHABLE_KEY.endsWith("_DEFAULT_VALUE")
}
