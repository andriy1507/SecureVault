package dev.spaceapps.secvault.feature.vault.presentation.backup

import dev.spaceapps.secvault.core.domain.model.BackupFormat
import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.FakeVaultKeysRepository
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.vault.domain.model.ImportResult
import dev.spaceapps.secvault.feature.vault.domain.usecase.ExportVaultUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.GetVaultAccountIdUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.ImportBackupUseCase
import dev.spaceapps.secvault.feature.vault.domain.usecase.ReadBackupInfoUseCase
import dev.spaceapps.secvault.feature.vault.presentation.FakeVaultBackupRepository
import dev.spaceapps.secvault.feature.vault.presentation.TYPED_TEST_WORDS
import dev.spaceapps.secvault.feature.vault.presentation.backup.BackupContract.Effect
import dev.spaceapps.secvault.feature.vault.presentation.backup.BackupContract.Error
import dev.spaceapps.secvault.feature.vault.presentation.backup.BackupContract.Intent
import dev.spaceapps.secvault.feature.vault.presentation.backup.BackupContract.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupViewModelTest {
    private val items = FakeVaultItemRepository(VaultItemFixtures.login(id = "a"), VaultItemFixtures.note(id = "b"))
    private val keys = FakeVaultKeysRepository(LockState.Unlocked)
    private val backups = FakeVaultBackupRepository()
    private val phrase = TYPED_TEST_WORDS.joinToString(" ")

    private fun viewModel() =
        BackupViewModel(
            ExportVaultUseCase(items, backups, keys),
            ReadBackupInfoUseCase(backups),
            ImportBackupUseCase(items, backups),
            GetVaultAccountIdUseCase(keys),
        )

    @Test
    fun exportAsksWhereToSaveThenReportsCount() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Export)
            assertTrue(vm.state.value.exporting)
            val file = assertIs<Effect.SaveFile>(effects.single()).file
            assertEquals(BackupFormat.fileName(TEST_ACCOUNT_ID), file.suggestedName)

            vm.onIntent(Intent.ExportWritten(saved = true))
            assertFalse(vm.state.value.exporting)
            assertEquals(Effect.Exported(2), effects.last())
        }

    @Test
    fun cancelledSaveShowsError() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Export)
            vm.onIntent(Intent.ExportWritten(saved = false))
            assertEquals(Error.FileNotSaved, vm.state.value.error)
            assertFalse(vm.state.value.exporting)
        }

    @Test
    fun exportFailureIsReported() =
        runViewModelTest {
            backups.exportError = IllegalStateException("no space")
            val vm = viewModel()
            vm.onIntent(Intent.Export)
            assertEquals(Error.ExportFailed("no space"), vm.state.value.error)
            assertFalse(vm.state.value.exporting)
        }

    @Test
    fun unreadableFileIsRejected() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.ImportPicked("junk"))
            assertEquals(Error.BackupUnreadable, vm.state.value.error)
            assertNull(vm.state.value.importContent)
        }

    @Test
    fun ownBackupIsNotFlaggedAsOtherAccount() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.ImportPicked("backup"))
            assertEquals(
                TEST_ACCOUNT_ID,
                vm.state.value.importInfo
                    ?.accountId,
            )
            assertFalse(vm.state.value.otherAccount)
        }

    @Test
    fun backupOfAnotherAccountIsFlagged() =
        runViewModelTest {
            keys.accountId = "OTHER-ACCOUNT"
            val vm = viewModel()
            vm.onIntent(Intent.ImportPicked("backup"))
            assertTrue(vm.state.value.otherAccount)
        }

    @Test
    fun importNeeds24Words() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.ImportPicked("backup"))
            vm.onIntent(Intent.PhraseChanged("too few words"))
            assertFalse(vm.state.value.canImport)
            vm.onIntent(Intent.PhraseChanged(phrase))
            assertTrue(vm.state.value.canImport)
        }

    @Test
    fun successfulImportClearsPhraseAndReportsResult() =
        runViewModelTest {
            backups.backupItems = listOf(VaultItemFixtures.note(id = "n", title = "New"))
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.ImportPicked("backup"))
            vm.onIntent(Intent.PhraseChanged(phrase))
            vm.onIntent(Intent.SubmitImport)
            assertEquals(State(), vm.state.value)
            assertEquals(listOf<Effect>(Effect.Imported(ImportResult(1, 0))), effects)
            assertEquals("New", items.item("n")?.title)
        }

    @Test
    fun wrongPhraseShowsMismatch() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.ImportPicked("backup"))
            vm.onIntent(Intent.PhraseChanged(TYPED_TEST_WORDS.reversed().joinToString(" ")))
            vm.onIntent(Intent.SubmitImport)
            assertEquals(Error.PhraseDoesNotMatch, vm.state.value.error)
            assertFalse(vm.state.value.importing)

            vm.onIntent(Intent.PhraseChanged(phrase))
            assertNull(vm.state.value.error)
        }

    @Test
    fun lockedVaultFailsImport() =
        runViewModelTest {
            items.locked = true
            val vm = viewModel()
            vm.onIntent(Intent.ImportPicked("backup"))
            vm.onIntent(Intent.PhraseChanged(phrase))
            vm.onIntent(Intent.SubmitImport)
            assertIs<Error.ImportFailed>(vm.state.value.error)
        }

    @Test
    fun cancelResetsAndBackCloses() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.ImportPicked("backup"))
            vm.onIntent(Intent.PhraseChanged(phrase))
            vm.onIntent(Intent.CancelImport)
            assertEquals(State(), vm.state.value)
            vm.onIntent(Intent.Back)
            assertEquals(listOf<Effect>(Effect.Close), effects)
        }

    @Test
    fun stateAndIntentsNeverPrintThePhrase() {
        val state = State(phrase = phrase)
        assertFalse(TYPED_TEST_WORDS.first() in state.toString())
        assertFalse(TYPED_TEST_WORDS.first() in Intent.PhraseChanged(phrase).toString())
    }
}
