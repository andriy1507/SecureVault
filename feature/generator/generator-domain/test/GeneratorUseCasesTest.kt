package dev.spaceapps.secvault.feature.generator.domain.usecase

import dev.spaceapps.secvault.core.domain.model.PasswordStrength
import dev.spaceapps.secvault.core.domain.usecase.PasswordCharsets
import dev.spaceapps.secvault.core.testing.SeededRandom
import dev.spaceapps.secvault.feature.generator.domain.model.GeneratedValue
import dev.spaceapps.secvault.feature.generator.domain.model.GeneratorMode
import dev.spaceapps.secvault.feature.generator.domain.model.PassphraseOptions
import dev.spaceapps.secvault.feature.generator.domain.model.PassphraseSeparator
import dev.spaceapps.secvault.feature.generator.domain.model.UsernameOptions
import dev.spaceapps.secvault.feature.generator.domain.model.UsernameType
import dev.spaceapps.secvault.feature.generator.domain.repository.GeneratorHistoryRepository
import dev.spaceapps.secvault.feature.generator.domain.repository.GeneratorWordsSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest

class GeneratorUseCasesTest {
    private val wordList = listOf("maple", "orbit", "velvet", "harbor", "quiet", "otter")
    private val words = GeneratorWordsSource { wordList }

    @Test
    fun wordUsernameIsTwoWordsAndANumber() =
        runTest {
            repeat(50) { seed ->
                val name = GenerateUsernameUseCase(SeededRandom(seed), words)(UsernameOptions(UsernameType.RandomWords))
                val parts = name.split(UsernameOptions.SEPARATOR)
                assertEquals(UsernameOptions.WORDS + 1, parts.size, name)
                assertTrue(parts.dropLast(1).all { it in wordList }, name)
                assertTrue(parts.last().toInt() in 0 until UsernameOptions.NUMBER_BOUND, name)
            }
        }

    @Test
    fun characterUsernameUsesUsernameCharset() =
        runTest {
            repeat(50) { seed ->
                val name =
                    GenerateUsernameUseCase(SeededRandom(seed), words)(UsernameOptions(UsernameType.RandomCharacters))
                assertEquals(UsernameOptions.RANDOM_CHARACTERS_LENGTH, name.length)
                assertTrue(name.all { it in PasswordCharsets.USERNAME }, name)
            }
        }

    @Test
    fun passphraseClampsWordCountAndHonoursOptions() =
        runTest {
            val generate = GeneratePassphraseUseCase(SeededRandom(), words)
            val plain = PassphraseOptions(
                words = 99,
                separator = PassphraseSeparator.entries.first(),
                capitalize = false,
                includeNumber = false,
            )
            val p = generate(plain)
            val parts = p.split(plain.separator.value)
            assertEquals(PassphraseOptions.MAX_WORDS, parts.size)
            assertTrue(parts.all { it in wordList }, p)

            val min = generate(plain.copy(words = 0)).split(plain.separator.value)
            assertEquals(PassphraseOptions.MIN_WORDS, min.size)
        }

    @Test
    fun passphraseCapitalisesOneWordAndAddsADigit() =
        runTest {
            val options = PassphraseOptions(words = 4, capitalize = true, includeNumber = true)
            repeat(20) { seed ->
                val parts = GeneratePassphraseUseCase(SeededRandom(seed), words)(options).split(options.separator.value)
                assertEquals(5, parts.size)
                assertTrue(parts.last().single().isDigit())
                assertEquals(1, parts.dropLast(1).count { it.first().isUpperCase() })
            }
        }

    @Test
    fun passphraseStrengthGrowsWithWords() {
        assertEquals(PasswordStrength.Fair, passphraseStrength(PassphraseOptions(words = 3)))
        assertEquals(PasswordStrength.Strong, passphraseStrength(PassphraseOptions(words = 4)))
        assertEquals(PasswordStrength.VeryStrong, passphraseStrength(PassphraseOptions(words = 5)))
    }

    @Test
    fun historyAddObserveClear() {
        val repo = object : GeneratorHistoryRepository {
            override val history = MutableStateFlow<List<GeneratedValue>>(emptyList())

            override fun add(value: GeneratedValue) {
                history.value = listOf(value) + history.value
            }

            override fun clear() {
                history.value = emptyList()
            }
        }
        val observed = ObserveGeneratorHistoryUseCase(repo)()
        AddToGeneratorHistoryUseCase(repo)("abc", GeneratorMode.Password)
        assertEquals(listOf("abc"), observed.value.map { it.value })
        assertEquals(GeneratorMode.Password, observed.value.single().mode)
        assertTrue(observed.value.single().createdAt > 0)

        ClearGeneratorHistoryUseCase(repo)()
        assertTrue(observed.value.isEmpty())
    }
}
