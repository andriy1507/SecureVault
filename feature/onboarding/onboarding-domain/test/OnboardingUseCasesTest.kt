package dev.spaceapps.secvault.feature.onboarding.domain.usecase

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.testing.FakeBackupRestorer
import dev.spaceapps.secvault.core.testing.FakeVaultKeysRepository
import dev.spaceapps.secvault.core.testing.SeededRandom
import dev.spaceapps.secvault.core.testing.TEST_RECOVERY_WORDS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class OnboardingUseCasesTest {
    private val keys = FakeVaultKeysRepository(LockState.NoVault)
    private val words = TEST_RECOVERY_WORDS

    @Test
    fun pickedWordsAreDistinctSortedAndInRange() {
        repeat(50) { seed ->
            val picked = PickConfirmationWordsUseCase(SeededRandom(seed))(totalWords = 24)
            assertEquals(ConfirmationPolicy.WORDS_TO_CONFIRM, picked.size)
            assertEquals(picked.sorted(), picked)
            assertEquals(picked.size, picked.toSet().size)
            assertTrue(picked.all { it in 0 until 24 })
        }
    }

    @Test
    fun pickingIsRandomAcrossSeeds() {
        val picks = (0 until 20).map { PickConfirmationWordsUseCase(SeededRandom(it))(24) }.toSet()
        assertTrue(picks.size > 1)
    }

    @Test
    fun choicesContainAskedWordsPlusDecoysFromThePhrase() {
        val asked = listOf(1, 5, 9)
        repeat(20) { seed ->
            val choices = BuildConfirmationChoicesUseCase(SeededRandom(seed))(words, asked)
            assertEquals(asked.size + ConfirmationPolicy.DECOYS, choices.size)
            assertTrue(choices.containsAll(asked.map { words[it] }))
            assertTrue(choices.all { it in words })
            assertEquals(choices.size, choices.toSet().size)
        }
    }

    @Test
    fun repeatedWordInPhraseIsNotUsedAsDecoy() {
        val phrase = listOf("same", "same", "other", "third", "fourth", "fifth")
        val choices = BuildConfirmationChoicesUseCase(SeededRandom())(phrase, askedIndices = listOf(0), decoys = 5)
        assertEquals(1, choices.count { it == "same" })
    }

    @Test
    fun verifyIgnoresCaseAndSpaces() {
        val verify = VerifyConfirmationWordsUseCase()
        assertTrue(verify(words, mapOf(0 to " WORD0 ", 3 to "word3")))
        assertFalse(verify(words, mapOf(0 to "word0", 3 to "word4")))
        assertFalse(verify(words, emptyMap()))
        assertFalse(verify(words, mapOf(99 to "word0")))
    }

    @Test
    fun createResumeAndCompleteVault() =
        runTest {
            assertTrue(CheckDeviceSecurityUseCase(keys)())
            assertFalse(HasPendingVaultUseCase(keys)())

            assertEquals(words, CreateVaultUseCase(keys)().recoveryWords)
            assertTrue(HasPendingVaultUseCase(keys)())
            assertEquals(words, ResumeVaultUseCase(keys)().recoveryWords)

            CompleteOnboardingUseCase(keys)()
            assertEquals(LockState.Unlocked, keys.lockState.value)
            assertFalse(HasPendingVaultUseCase(keys)())
        }

    @Test
    fun createFailsOnInsecureDevice() =
        runTest {
            keys.deviceSecure = false
            keys.createError = VaultError.DeviceNotSecure()
            assertFalse(CheckDeviceSecurityUseCase(keys)())
            assertFailsWith<VaultError.DeviceNotSecure> { CreateVaultUseCase(keys)() }
        }

    @Test
    fun restoreReadsInfoAndRestores() =
        runTest {
            val restorer = FakeBackupRestorer()
            assertEquals(3, ReadRestoreInfoUseCase(restorer)("backup").itemCount)
            assertFailsWith<VaultError.UnsupportedBackup> { ReadRestoreInfoUseCase(restorer)("junk") }

            RestoreAccountUseCase(restorer)("backup", words)
            assertEquals(words, restorer.restoredWith)
        }
}
