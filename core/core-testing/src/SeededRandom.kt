package dev.spaceapps.secvault.core.testing

import dev.spaceapps.secvault.core.domain.security.SecureRandomSource
import kotlin.random.Random

/**
 * Deterministic [SecureRandomSource] for tests. NOT secure: production code must use CryptoSecureRandom.
 */
class SeededRandom(
    seed: Int = 42,
) : SecureRandomSource {
    private val random = Random(seed)

    override fun nextInt(until: Int) = random.nextInt(until)
}
