package io.github.asterlywin.navora.desktop

import java.util.Locale
import java.util.Properties

/** Desktop fa/en strings. Same rule as Android: no hardcoded UI text. */
class DesktopStrings(val persian: Boolean) {

    private val props: Properties = Properties().apply {
        val name = if (persian) "strings_fa.properties" else "strings_en.properties"
        val stream = DesktopStrings::class.java.getResourceAsStream(name)
            ?: error("missing $name")
        stream.reader(Charsets.UTF_8).use { load(it) }
    }

    val rtl: Boolean get() = persian

    fun get(key: String): String = props.getProperty(key) ?: key

    fun format(key: String, vararg args: Any?): String =
        String.format(Locale.ROOT, get(key), *args)

    companion object {
        /** All keys of one language file; used by the parity test. */
        fun keys(persian: Boolean): Set<String> {
            val name = if (persian) "strings_fa.properties" else "strings_en.properties"
            val props = Properties()
            DesktopStrings::class.java.getResourceAsStream(name)
                ?.reader(Charsets.UTF_8)?.use { props.load(it) }
            return props.stringPropertyNames()
        }
    }
}
