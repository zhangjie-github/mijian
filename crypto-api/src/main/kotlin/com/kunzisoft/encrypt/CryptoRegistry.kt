package com.kunzisoft.encrypt

import java.util.ServiceLoader

/**
 * Resolves the active [CryptoProvider].
 *
 * Explicit registration via [register] takes precedence over [ServiceLoader]
 * discovery so platforms (e.g. Android native/BC fallback or tests) can pin a
 * provider deterministically.
 */
object CryptoRegistry {

    @Volatile
    private var explicit: CryptoProvider? = null

    @Volatile
    private var discovered: CryptoProvider? = null

    fun register(provider: CryptoProvider) {
        explicit = provider
    }

    fun clearExplicit() {
        explicit = null
    }

    val provider: CryptoProvider
        get() = explicit ?: discovered ?: synchronized(this) {
            explicit ?: discovered ?: loadViaServiceLoader().also { discovered = it }
        }

    private fun loadViaServiceLoader(): CryptoProvider {
        val loader = ServiceLoader.load(
            CryptoProvider::class.java,
            CryptoProvider::class.java.classLoader
        )
        return loader.firstOrNull()
            ?: throw IllegalStateException(
                "No CryptoProvider registered. Add :crypto-bc to runtime classpath or call CryptoRegistry.register(...)."
            )
    }
}
