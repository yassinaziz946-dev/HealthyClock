package com.healthyclock.core

import android.content.Context

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("hc", Context.MODE_PRIVATE)
    fun lang(c: Context) = p(c).getString("lang", "ar") ?: "ar"
    fun patient(c: Context) = p(c).getString("patient", "") ?: ""
    fun phone(c: Context) = p(c).getString("phone", "") ?: ""
    fun apiKey(c: Context) = p(c).getString("apikey", "") ?: ""
    fun onboarded(c: Context) = p(c).getBoolean("onboarded", false)
    fun save(c: Context, lang: String, patient: String, phone: String, key: String, onboarded: Boolean) =
        p(c).edit().putString("lang", lang).putString("patient", patient).putString("phone", phone)
            .putString("apikey", key).putBoolean("onboarded", onboarded).apply()
}
