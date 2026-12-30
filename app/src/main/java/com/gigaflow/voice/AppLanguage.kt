package com.gigaflow.voice

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build

/** Android applies the language chosen for this app to activities only. Services and toasts need this context. */
fun Context.withAppLanguage(): Context {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val locales = getSystemService(LocaleManager::class.java).applicationLocales
    if (locales.isEmpty) return this
    return createConfigurationContext(Configuration().apply { setLocales(locales) })
}
