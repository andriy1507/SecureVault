package dev.spaceapps.secvault.feature.vault.domain

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.BackupInfo
import dev.spaceapps.secvault.core.domain.model.VaultItem
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import dev.spaceapps.secvault.core.testing.TEST_RECOVERY_WORDS
import dev.spaceapps.secvault.feature.vault.domain.model.DecryptedBackup
import dev.spaceapps.secvault.feature.vault.domain.model.TotpCode
import dev.spaceapps.secvault.feature.vault.domain.repository.TotpGenerator
import dev.spaceapps.secvault.feature.vault.domain.repository.VaultBackupRepository

/** Treats [validSecrets] as valid and returns a fixed code for them. */
class FakeTotpGenerator(
    vararg validSecrets: String,
) : TotpGenerator {
    private val valid = validSecrets.toSet()
    var lastNow: Long? = null

    override suspend fun generate(
        secret: String,
        nowEpochMillis: Long,
    ): TotpCode? {
        lastNow = nowEpochMillis
        return if (secret in valid) TotpCode("123456", periodSeconds = 30, secondsRemaining = 10) else null
    }
}

/** "Encrypts" by remembering items; only [TEST_RECOVERY_WORDS] opens a backup. */
class FakeVaultBackupRepository(
    var backupItems: List<VaultItem> = emptyList(),
    var accountId: String = TEST_ACCOUNT_ID,
) : VaultBackupRepository {
    var exported: List<VaultItem>? = null

    override suspend fun export(
        items: List<VaultItem>,
        createdAt: Long,
    ): String {
        exported = items
        return "backup"
    }

    override fun readInfo(content: String): BackupInfo {
        if (content != "backup") throw VaultError.UnsupportedBackup()
        return BackupInfo(accountId, createdAt = 0, itemCount = backupItems.size)
    }

    override suspend fun decrypt(
        content: String,
        words: List<String>,
    ): DecryptedBackup {
        if (content != "backup") throw VaultError.UnsupportedBackup()
        if (words.size != TEST_RECOVERY_WORDS.size) throw VaultError.InvalidRecoveryPhrase()
        if (words != TEST_RECOVERY_WORDS) throw VaultError.RecoveryPhraseMismatch()
        return DecryptedBackup(accountId, byteArrayOf(1), backupItems)
    }
}
