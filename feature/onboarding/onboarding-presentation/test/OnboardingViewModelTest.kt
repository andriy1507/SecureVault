package dev.spaceapps.secvault.feature.onboarding.presentation

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.testing.FakeBackupRestorer
import dev.spaceapps.secvault.core.testing.FakeVaultKeysRepository
import dev.spaceapps.secvault.core.testing.SeededRandom
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import dev.spaceapps.secvault.core.testing.TEST_RECOVERY_WORDS
import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.BuildConfirmationChoicesUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.CheckDeviceSecurityUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.CompleteOnboardingUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.CreateVaultUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.HasPendingVaultUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.PickConfirmationWordsUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.ReadRestoreInfoUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.RestoreAccountUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.ResumeVaultUseCase
import dev.spaceapps.secvault.feature.onboarding.domain.usecase.VerifyConfirmationWordsUseCase
import dev.spaceapps.secvault.feature.onboarding.presentation.OnboardingContract.Effect
import dev.spaceapps.secvault.feature.onboarding.presentation.OnboardingContract.Error
import dev.spaceapps.secvault.feature.onboarding.presentation.OnboardingContract.Intent
import dev.spaceapps.secvault.feature.onboarding.presentation.OnboardingContract.State
import dev.spaceapps.secvault.feature.onboarding.presentation.OnboardingContract.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnboardingViewModelTest {
    private val keys = FakeVaultKeysRepository(LockState.NoVault)
    private val restorer = FakeBackupRestorer()

    /** 24 letter-only test words: the phrase parser drops digits. */
    private val restoreWords = List(24) { "w" + ('a' + it) }

    private fun viewModel() =
        OnboardingViewModel(
            CheckDeviceSecurityUseCase(keys),
            CreateVaultUseCase(keys),
            CompleteOnboardingUseCase(keys),
            PickConfirmationWordsUseCase(SeededRandom()),
            BuildConfirmationChoicesUseCase(SeededRandom()),
            VerifyConfirmationWordsUseCase(),
            ReadRestoreInfoUseCase(restorer),
            RestoreAccountUseCase(restorer),
            HasPendingVaultUseCase(keys),
            ResumeVaultUseCase(keys),
        )

    private val OnboardingViewModel.s: State get() = state.value

    /** Drives the create flow up to the confirm step. */
    private fun OnboardingViewModel.toConfirmStep() {
        onIntent(Intent.Start)
        onIntent(Intent.IdSeen)
        onIntent(Intent.PhraseSavedChanged(true))
        onIntent(Intent.PhraseWrittenDown)
    }

    private fun OnboardingViewModel.answerCorrectly() =
        s.confirmIndices.forEach { onIntent(Intent.ChoiceTapped(s.words[it])) }

    // --- Create ---------------------------------------------------------------------------------

    @Test
    fun startsOnWelcomeAndChecksForPendingVault() =
        runViewModelTest {
            assertEquals(Step.Welcome, viewModel().s.step)
            assertFalse(viewModel().s.canResume)
            keys.pendingVault = true
            assertTrue(viewModel().s.canResume)
        }

    @Test
    fun insecureDeviceAsksForScreenLock() =
        runViewModelTest {
            keys.deviceSecure = false
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Start)
            assertEquals(Step.DeviceNotSecure, vm.s.step)
            assertEquals(listOf<Effect>(Effect.OpenSecuritySettings), effects)
        }

    @Test
    fun createShowsIdThenPhrase() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Start)
            assertEquals(Step.ShowId, vm.s.step)
            assertEquals(TEST_ACCOUNT_ID, vm.s.accountId)
            assertEquals(TEST_RECOVERY_WORDS, vm.s.words)
            vm.onIntent(Intent.IdSeen)
            assertEquals(Step.ShowPhrase, vm.s.step)
        }

    @Test
    fun cannotContinueUntilPhraseIsMarkedSaved() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Start)
            vm.onIntent(Intent.IdSeen)
            vm.onIntent(Intent.PhraseWrittenDown)
            assertEquals(Step.ShowPhrase, vm.s.step)
        }

    @Test
    fun createErrorsMapToStates() =
        runViewModelTest {
            keys.createError = VaultError.AuthCancelled()
            val vm = viewModel()
            vm.onIntent(Intent.Start)
            assertEquals(Step.Welcome, vm.s.step)
            assertEquals(Error.UnlockNeeded, vm.s.error)

            keys.createError = VaultError.DeviceNotSecure()
            vm.onIntent(Intent.Start)
            assertEquals(Step.DeviceNotSecure, vm.s.step)

            keys.createError = IllegalStateException("boom")
            vm.onIntent(Intent.Start)
            assertEquals(Error.CreateFailed("boom"), vm.s.error)
        }

    @Test
    fun confirmStepAsksThreeWordsWithChoices() =
        runViewModelTest {
            val vm = viewModel()
            vm.toConfirmStep()
            assertEquals(Step.ConfirmPhrase, vm.s.step)
            assertEquals(3, vm.s.confirmIndices.size)
            assertTrue(vm.s.choices.containsAll(vm.s.confirmIndices.map { vm.s.words[it] }))
            assertEquals(listOf(null, null, null), vm.s.answers)
            assertFalse(vm.s.canSubmitConfirmation)
        }

    @Test
    fun choicesFillSlotsInOrderWithoutDuplicates() =
        runViewModelTest {
            val vm = viewModel()
            vm.toConfirmStep()
            val first = vm.s.choices[0]
            vm.onIntent(Intent.ChoiceTapped(first))
            vm.onIntent(Intent.ChoiceTapped(first))
            assertEquals(listOf(first, null, null), vm.s.answers)

            vm.onIntent(Intent.SlotCleared(0))
            assertEquals(listOf(null, null, null), vm.s.answers)
            vm.onIntent(Intent.SlotCleared(7)) // out of range is ignored
        }

    @Test
    fun wrongWordsClearAnswersAndShowError() =
        runViewModelTest {
            val vm = viewModel()
            vm.toConfirmStep()
            val wrong = vm.s.choices.filter { it !in vm.s.confirmIndices.map { i -> vm.s.words[i] } }
            vm.s.confirmIndices.indices
                .forEach { vm.onIntent(Intent.ChoiceTapped(wrong[it])) }
            vm.onIntent(Intent.SubmitConfirmation)
            assertEquals(Error.WordsDontMatch, vm.s.error)
            assertEquals(listOf(null, null, null), vm.s.answers)
            assertEquals(0, keys.completeCalls)
        }

    @Test
    fun rightWordsCompleteOnboardingAndDropThePhrase() =
        runViewModelTest {
            val vm = viewModel()
            vm.toConfirmStep()
            vm.answerCorrectly()
            vm.onIntent(Intent.SubmitConfirmation)
            assertEquals(1, keys.completeCalls)
            assertEquals(LockState.Unlocked, keys.lockState.value)
            assertEquals(State(step = Step.Finishing), vm.s)
        }

    @Test
    fun completeFailureReturnsToConfirmStep() =
        runViewModelTest {
            keys.completeError = IllegalStateException("disk")
            val vm = viewModel()
            vm.toConfirmStep()
            vm.answerCorrectly()
            vm.onIntent(Intent.SubmitConfirmation)
            assertEquals(Step.ConfirmPhrase, vm.s.step)
            assertEquals(Error.FinishFailed("disk"), vm.s.error)
        }

    @Test
    fun backWalksTheCreateFlowBackwards() =
        runViewModelTest {
            val vm = viewModel()
            vm.toConfirmStep()
            vm.onIntent(Intent.Back)
            assertEquals(Step.ShowPhrase, vm.s.step)
            vm.onIntent(Intent.Back)
            assertEquals(Step.ShowId, vm.s.step)
            vm.onIntent(Intent.Back)
            assertEquals(State(), vm.s)
        }

    @Test
    fun resumeShowsPhraseOfPendingVault() =
        runViewModelTest {
            keys.pendingVault = true
            val vm = viewModel()
            vm.onIntent(Intent.Resume)
            assertEquals(Step.ShowPhrase, vm.s.step)
            assertEquals(TEST_RECOVERY_WORDS, vm.s.words)
        }

    @Test
    fun resumeWithoutPendingVaultHidesTheOption() =
        runViewModelTest {
            keys.pendingVault = true
            keys.resumeError = VaultError.NoVault()
            val vm = viewModel()
            vm.onIntent(Intent.Resume)
            assertEquals(Step.Welcome, vm.s.step)
            assertFalse(vm.s.canResume)
            assertNull(vm.s.error)
        }

    @Test
    fun stateNeverPrintsTheRecoveryWords() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Start)
            assertFalse(TEST_RECOVERY_WORDS.any { it in vm.s.toString() })
        }

    // --- Restore --------------------------------------------------------------------------------

    private fun OnboardingViewModel.toRestorePhrase() {
        onIntent(Intent.StartRestore)
        onIntent(Intent.BackupPicked("backup"))
    }

    @Test
    fun unreadableFileStaysOnPickStep() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.StartRestore)
            vm.onIntent(Intent.BackupPicked("not a backup"))
            assertEquals(Step.RestorePickFile, vm.s.step)
            assertEquals(Error.BackupUnreadable, vm.s.error)
        }

    @Test
    fun pickedBackupShowsItsInfo() =
        runViewModelTest {
            val vm = viewModel()
            vm.toRestorePhrase()
            assertEquals(Step.RestorePhrase, vm.s.step)
            assertEquals(TEST_ACCOUNT_ID, vm.s.backupInfo?.accountId)
        }

    @Test
    fun restoreNeeds24Words() =
        runViewModelTest {
            val vm = viewModel()
            vm.toRestorePhrase()
            vm.onIntent(Intent.RestorePhraseChanged(restoreWords.take(23).joinToString(" ")))
            assertFalse(vm.s.canSubmitRestore)
            vm.onIntent(Intent.SubmitRestore)
            assertNull(restorer.restoredWith)

            vm.onIntent(Intent.RestorePhraseChanged(restoreWords.joinToString(" ")))
            assertTrue(vm.s.canSubmitRestore)
        }

    @Test
    fun restoreSucceedsAndDropsThePhrase() =
        runViewModelTest {
            val vm = viewModel()
            vm.toRestorePhrase()
            vm.onIntent(Intent.RestorePhraseChanged(restoreWords.joinToString("\n").uppercase()))
            vm.onIntent(Intent.SubmitRestore)
            assertEquals(restoreWords, restorer.restoredWith)
            assertEquals(State(step = Step.Restoring), vm.s)
        }

    @Test
    fun restoreOnInsecureDeviceAsksForScreenLock() =
        runViewModelTest {
            keys.deviceSecure = false
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.toRestorePhrase()
            vm.onIntent(Intent.RestorePhraseChanged(restoreWords.joinToString(" ")))
            vm.onIntent(Intent.SubmitRestore)
            assertEquals(Error.DeviceLockNeeded, vm.s.error)
            assertEquals(listOf<Effect>(Effect.OpenSecuritySettings), effects)
            assertNull(restorer.restoredWith)
        }

    @Test
    fun restoreErrorsMapToMessages() =
        runViewModelTest {
            val cases = mapOf(
                VaultError.InvalidRecoveryPhrase() to (Error.InvalidPhrase to Step.RestorePhrase),
                VaultError.RecoveryPhraseMismatch() to (Error.PhraseDoesNotMatch to Step.RestorePhrase),
                VaultError.UnsupportedBackup() to (Error.BackupUnreadable to Step.RestorePickFile),
                VaultError.AuthCancelled() to (Error.UnlockNeeded to Step.RestorePhrase),
                IllegalStateException("x") to (Error.RestoreFailed("x") to Step.RestorePhrase),
            )
            for ((thrown, expected) in cases) {
                restorer.restoreError = thrown
                val vm = viewModel()
                vm.toRestorePhrase()
                vm.onIntent(Intent.RestorePhraseChanged(restoreWords.joinToString(" ")))
                vm.onIntent(Intent.SubmitRestore)
                assertEquals(expected.first, vm.s.error, thrown.toString())
                assertEquals(expected.second, vm.s.step, thrown.toString())
            }
        }

    @Test
    fun backFromRestorePhraseClearsTypedWords() =
        runViewModelTest {
            val vm = viewModel()
            vm.toRestorePhrase()
            vm.onIntent(Intent.RestorePhraseChanged("some words"))
            vm.onIntent(Intent.Back)
            assertEquals(Step.RestorePickFile, vm.s.step)
            assertEquals("", vm.s.restorePhrase)
            vm.onIntent(Intent.Back)
            assertEquals(State(), vm.s)
        }
}
