package dev.spaceapps.secvault.feature.vault.domain.usecase

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.BackupFormat
import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.testing.FakeVaultItemRepository
import dev.spaceapps.secvault.core.testing.FakeVaultKeysRepository
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import dev.spaceapps.secvault.core.testing.TEST_RECOVERY_WORDS
import dev.spaceapps.secvault.core.testing.VaultItemFixtures
import dev.spaceapps.secvault.feature.vault.domain.FakeVaultBackupRepository
import dev.spaceapps.secvault.feature.vault.domain.model.ImportResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class BackupUseCasesTest {
    private val existing = VaultItemFixtures.login(id = "a", title = "Mail", username = "me", url = "https://mail.com")
    private val trashed = VaultItemFixtures.note(id = "t", trashedAt = 1)
    private val items = FakeVaultItemRepository(existing, trashed)
    private val keys = FakeVaultKeysRepository(LockState.Unlocked)
    private val backups = FakeVaultBackupRepository()

    @Test
    fun exportSkipsTrashAndNamesFileByAccount() =
        runTest {
            val file = ExportVaultUseCase(items, backups, keys)()
            assertEquals(BackupFormat.fileName(TEST_ACCOUNT_ID), file.suggestedName)
            assertEquals(1, file.itemCount)
            assertEquals(listOf("a"), backups.exported?.map { it.id })
        }

    @Test
    fun exportWithoutVaultFails() =
        runTest {
            keys.accountId = null
            assertFailsWith<VaultError.NoVault> { ExportVaultUseCase(items, backups, keys)() }
        }

    @Test
    fun exportWhileLockedFails() =
        runTest {
            items.locked = true
            assertFailsWith<VaultError.Locked> { ExportVaultUseCase(items, backups, keys)() }
        }

    @Test
    fun importSkipsDuplicatesIgnoringCaseAndSpaces() =
        runTest {
            backups.backupItems = listOf(
                existing.copy(id = "other-id", title = " MAIL ", username = "Me"),
                VaultItemFixtures.note(id = "n", title = "New"),
            )
            val result = ImportBackupUseCase(items, backups)("backup", TEST_RECOVERY_WORDS)
            assertEquals(ImportResult(imported = 1, skipped = 1), result)
            assertEquals("New", items.item("n")?.title)
        }

    @Test
    fun importGivesNewIdWhenTakenByTrashedItemAndClearsTrash() =
        runTest {
            backups.backupItems = listOf(VaultItemFixtures.login(id = "t", title = "Bank", trashedAt = 9))
            ImportBackupUseCase(items, backups)("backup", TEST_RECOVERY_WORDS)
            val imported = items.items.value.values
                .single { it.title == "Bank" }
            assertNotEquals("t", imported.id)
            assertNull(imported.trashedAt)
        }

    @Test
    fun wrongPhraseImportsNothing() =
        runTest {
            backups.backupItems = listOf(VaultItemFixtures.note(id = "n"))
            val wrong = TEST_RECOVERY_WORDS.reversed()
            assertFailsWith<VaultError.RecoveryPhraseMismatch> { ImportBackupUseCase(items, backups)("backup", wrong) }
            assertNull(items.item("n"))
        }

    @Test
    fun restoreKeepsAccountIdAndImportsItems() =
        runTest {
            val fresh = FakeVaultItemRepository()
            val newDevice = FakeVaultKeysRepository(LockState.NoVault, accountId = null)
            backups.backupItems = listOf(VaultItemFixtures.note(id = "n"), VaultItemFixtures.login(id = "l"))

            val result = RestoreFromBackupUseCase(fresh, backups, newDevice)("backup", TEST_RECOVERY_WORDS)

            assertEquals(ImportResult(2, 0), result)
            assertEquals(TEST_ACCOUNT_ID, newDevice.restoredAccountId)
            assertEquals(LockState.Unlocked, newDevice.lockState.value)
        }

    @Test
    fun restoreWithWrongPhraseTouchesNothing() =
        runTest {
            val newDevice = FakeVaultKeysRepository(LockState.NoVault, accountId = null)
            assertFailsWith<VaultError.InvalidRecoveryPhrase> {
                RestoreFromBackupUseCase(items, backups, newDevice)("backup", listOf("too", "short"))
            }
            assertNull(newDevice.restoredWords)
            assertEquals(LockState.NoVault, newDevice.lockState.value)
        }

    @Test
    fun restorerAdaptsUseCasesForOnboarding() =
        runTest {
            val newDevice = FakeVaultKeysRepository(LockState.NoVault, accountId = null)
            val restorer = VaultBackupRestorer(
                ReadBackupInfoUseCase(backups),
                RestoreFromBackupUseCase(FakeVaultItemRepository(), backups, newDevice),
            )
            assertEquals(TEST_ACCOUNT_ID, restorer.readInfo("backup").accountId)
            assertFailsWith<VaultError.UnsupportedBackup> { restorer.readInfo("not a backup") }
            restorer.restore("backup", TEST_RECOVERY_WORDS)
            assertTrue(newDevice.lockState.value == LockState.Unlocked)
        }

    @Test
    fun accountIdIsNullWithoutVault() =
        runTest {
            assertEquals(TEST_ACCOUNT_ID, GetVaultAccountIdUseCase(keys)())
            keys.accountId = null
            assertNull(GetVaultAccountIdUseCase(keys)())
        }
}
