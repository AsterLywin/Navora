package io.github.asterlywin.navora

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.icu.text.PluralRules
import android.os.Build
import io.github.asterlywin.navora.core.media.LanguagePack
import io.github.asterlywin.navora.core.media.LanguagePackStore
import java.io.File
import java.util.Locale

/**
 * App-side language-pack plumbing: private storage location and the
 * Resources override that makes a downloaded pack the UI language.
 * fa/en stay built-in; a pack overrides English per key, missing
 * keys fall back to English, and nothing can render blank.
 */
object LanguagePackFiles {
    fun store(context: Context): LanguagePackStore =
        LanguagePackStore(File(context.filesDir, "language-packs"))

    /** Load the pack named by the bootstrap preference, if valid. */
    fun loadSelected(context: Context, code: String): LanguagePack? =
        store(context).load(code)
}

/**
 * Resources that answer string/plural lookups from [pack] first.
 * The entry name of the resource id is the pack key; unknown ids
 * and missing keys delegate to the real (English-configured)
 * resources. Format args are applied with the pack locale; a
 * formatting failure falls back to the built-in string instead of
 * crashing (packs are placeholder-validated, this is belt+braces).
 */
class LanguagePackResources(
    private val baseResources: Resources,
    private val pack: LanguagePack,
    private val locale: Locale,
) : Resources(
    baseResources.assets,
    baseResources.displayMetrics,
    baseResources.configuration,
) {
    // Fallbacks delegate to the real base Resources object, never
    // to super: Resources.getString(id) internally calls
    // getText(id), so super.getString() + an overridden getText()
    // recursed forever on the first key missing from the pack
    // (StackOverflowError crash loop on every pack, since packs
    // are partial by design). Delegating to baseResources keeps
    // the whole lookup inside the real implementation.

    @Deprecated("Deprecated in Java")
    override fun updateConfiguration(
        config: Configuration?,
        metrics: android.util.DisplayMetrics?,
    ) {
        super.updateConfiguration(config, metrics)
        @Suppress("DEPRECATION")
        baseResources.updateConfiguration(config, metrics)
    }

    private fun keyOf(id: Int): String? =
        runCatching { getResourceEntryName(id) }.getOrNull()

    override fun getString(id: Int): String {
        val key = keyOf(id)
        val text = key?.let { pack.strings[it] }
        return text?.takeIf { it.isNotBlank() } ?: baseResources.getString(id)
    }

    override fun getString(id: Int, vararg formatArgs: Any?): String {
        val key = keyOf(id)
        val text = key?.let { pack.strings[it] }
            ?.takeIf { it.isNotBlank() }
            ?: return baseResources.getString(id, *formatArgs)
        return runCatching {
            String.format(locale, text, *formatArgs)
        }.getOrElse { baseResources.getString(id, *formatArgs) }
    }

    override fun getText(id: Int): CharSequence {
        val key = keyOf(id)
        val text = key?.let { pack.strings[it] }
        return text?.takeIf { it.isNotBlank() }
            ?: baseResources.getText(id)
    }

    override fun getQuantityString(id: Int, quantity: Int): String =
        getQuantityString(id, quantity, quantity)

    override fun getQuantityString(
        id: Int,
        quantity: Int,
        vararg formatArgs: Any?,
    ): String {
        val key = keyOf(id)
        val category = runCatching {
            PluralRules.forLocale(locale).select(quantity.toDouble())
        }.getOrDefault("other")
        val text = key?.let { pack.plural(it, category) }
            ?.takeIf { it.isNotBlank() }
            ?: return baseResources.getQuantityString(id, quantity, *formatArgs)
        return runCatching {
            String.format(locale, text, *formatArgs)
        }.getOrElse {
            baseResources.getQuantityString(id, quantity, *formatArgs)
        }
    }
}

/** Context wrapper carrying [LanguagePackResources]. */
class LanguagePackContext(
    base: Context,
    pack: LanguagePack,
    locale: Locale,
) : ContextWrapper(base) {
    private val packResources =
        LanguagePackResources(base.resources, pack, locale)

    override fun getResources(): Resources = packResources
}

/**
 * Build the pack-applied base context: locale = pack code, layout
 * direction from the pack's rtl flag, resources overridden by the
 * pack. English resources underneath provide the per-key fallback.
 */
fun Context.withLanguagePack(pack: LanguagePack): Context {
    val locale = Locale.forLanguageTag(pack.meta.code)
    Locale.setDefault(locale)
    val config = Configuration(resources.configuration)
    config.setLocale(Locale.ENGLISH)
    config.setLayoutDirection(
        if (pack.meta.rtl) Locale("fa") else Locale.ENGLISH,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        config.setLocales(android.os.LocaleList(locale, Locale.ENGLISH))
    }
    val englishContext = createConfigurationContext(config)
    return LanguagePackContext(englishContext, pack, locale)
}
