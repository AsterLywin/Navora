package io.github.asterlywin.navora.core.model

/**
 * Outbound proxy for Navora's network traffic (radio streams, WebDAV/FTP/SMB
 * sources, LRCLIB, update check, playlist/directory fetches). NONE is the
 * default and keeps every client's previous behaviour (including the system
 * proxy selector where the platform client already honoured it).
 */
enum class ProxyType(val defaultPort: Int) {
    NONE(0),
    HTTP(8080),
    SOCKS5(1080),
}

/**
 * One proxy configuration. Deliberately has NO password field: like network
 * source passwords, the proxy password lives only in the Android
 * Keystore-backed credential store and is never written to a backup. The
 * config itself is kept out of
 * [io.github.asterlywin.navora.core.settingsschema.NavoraSettings] (so it
 * never rides the settings-only export); it is stored with the network
 * sources and carried by the full backup v2 as its own section, like the
 * network sources themselves.
 */
data class ProxyConfig(
    val type: ProxyType = ProxyType.NONE,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    /** Connect directly to local/LAN hosts (NAS, router, localhost). */
    val bypassLocal: Boolean = true,
) {
    fun sanitized(): ProxyConfig = copy(
        host = host.filter { it > ' ' }
            .removePrefix("http://").removePrefix("https://")
            .removePrefix("socks5://").removePrefix("socks://")
            .trim('/').removeSurrounding("[", "]").take(255),
        port = port.coerceIn(0, 65535),
        // Control characters would break HTTP/SOCKS auth framing.
        username = username.filter { it >= ' ' }.trim().take(128),
    )

    /** True when this config should actually route traffic. */
    val isEnabled: Boolean
        get() {
            val clean = sanitized()
            return clean.type != ProxyType.NONE && clean.host.isNotBlank() &&
                clean.host.none { it == '/' || it == '@' } &&
                clean.port in 1..65535
        }

    /** Whether a connection to [targetHost] goes through this proxy. */
    fun shouldProxy(targetHost: String?): Boolean =
        isEnabled && !(bypassLocal && isLocalHost(targetHost))

    companion object {
        /**
         * Local/LAN host test for [bypassLocal]: localhost and mDNS names,
         * dotless intranet names, and private/loopback/link-local IP
         * literals. Hostnames are judged by name only — a public name that
         * resolves to a private address is not detected (no DNS lookup is
         * done on the connect path).
         */
        fun isLocalHost(rawHost: String?): Boolean {
            val host = rawHost?.trim()?.trim('[', ']')?.lowercase()
                ?.removeSuffix(".")
                .orEmpty()
            if (host.isEmpty()) return true
            if (host == "localhost" || host.endsWith(".localhost") ||
                host.endsWith(".local")
            ) {
                return true
            }
            if (':' in host) return isLocalIpv6(host)
            val parts = host.split('.')
            if (parts.size == 4 && parts.all { part ->
                    part.isNotEmpty() && part.all { it.isDigit() }
                }
            ) {
                val octets = parts.map { it.toIntOrNull() ?: return false }
                if (octets.any { it !in 0..255 }) return false
                val (a, b) = octets[0] to octets[1]
                return a == 0 || a == 10 || a == 127 ||
                    (a == 172 && b in 16..31) ||
                    (a == 192 && b == 168) ||
                    (a == 169 && b == 254) ||
                    (a == 100 && b in 64..127)
            }
            // A dotless name ("nas", "router") only resolves on the LAN.
            return '.' !in host
        }

        private fun isLocalIpv6(host: String): Boolean {
            val zoneFree = host.substringBefore('%')
            if (zoneFree == "::1" || zoneFree == "::") return true
            val first = zoneFree.substringBefore(':').toIntOrNull(16) ?: return false
            // fe80::/10 link-local, fc00::/7 unique-local.
            return first in 0xFE80..0xFEBF || first in 0xFC00..0xFDFF
        }
    }
}

/** Result of the settings "test connection" action (no credentials inside). */
data class ProxyTestOutcome(
    val success: Boolean,
    val latencyMs: Long = 0L,
    /** Short machine-readable failure kind ("timeout", "auth", …), null on success. */
    val errorKind: String? = null,
)
