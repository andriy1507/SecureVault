package dev.spaceapps.secvault.core.testing

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.BackupInfo
import dev.spaceapps.secvault.core.domain.repository.BackupRestorer

/** Accepts only [validContent]; [restoreError] makes [restore] throw. */
class FakeBackupRestorer(
    var info: BackupInfo = BackupInfo(TEST_ACCOUNT_ID, createdAt = 1_000L, itemCount = 3),
    var validContent: String = "backup",
) : BackupRestorer {
    var restoreError: Throwable? = null
    var restoredWith: List<String>? = null

    override fun readInfo(content: String): BackupInfo {
        if (content != validContent) throw VaultError.UnsupportedBackup()
        return info
    }

    override suspend fun restore(
        content: String,
        words: List<String>,
    ) {
        restoreError?.let { throw it }
        if (content != validContent) throw VaultError.UnsupportedBackup()
        restoredWith = words
    }
}
