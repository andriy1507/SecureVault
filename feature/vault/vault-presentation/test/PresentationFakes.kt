package dev.spaceapps.secvault.feature.vault.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.BackupInfo
import dev.spaceapps.secvault.core.domain.model.VaultItem
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import dev.spaceapps.secvault.core.testing.TEST_RECOVERY_WORDS
import dev.spaceapps.secvault.feature.vault.domain.model.DecryptedBackup
import dev.spaceapps.secvault.feature.vault.domain.model.TotpCode
import dev.spaceapps.secvault.feature.vault.domain.repository.TotpGenerator
import dev.spaceapps.secvault.feature.vault.domain.repository.VaultBackupRepository
import kotlinx.coroutines.cancel

/** Valid for [validSecrets]; the code counts how many codes were generated, so refreshes are visible. */
class FakeTotpGenerator(
    vararg validSecrets: String,
) : TotpGenerator {
    private val valid = validSecrets.toSet()
    var calls = 0

    override suspend fun generate(
        secret: String,
        nowEpochMillis: Long,
    ): TotpCode? {
        if (secret !in valid) return null
        calls++
        return TotpCode(calls.toString().padStart(6, '0'), periodSeconds = 30, secondsRemaining = 10)
    }
}

/** Letter-only test phrase: the phrase parser drops digits, so [TEST_RECOVERY_WORDS] can't be typed. */
val TYPED_TEST_WORDS: List<String> = List(TEST_RECOVERY_WORDS.size) { "w" + ('a' + it) }

/** Only [TYPED_TEST_WORDS] opens the "backup" content. */
class FakeVaultBackupRepository(
    var backupItems: List<VaultItem> = emptyList(),
) : VaultBackupRepository {
    var exportError: Throwable? = null

    override suspend fun export(
        items: List<VaultItem>,
        createdAt: Long,
    ): String {
        exportError?.let { throw it }
        return "backup"
    }

    override fun readInfo(content: String): BackupInfo {
        if (content != "backup") throw VaultError.UnsupportedBackup()
        return BackupInfo(TEST_ACCOUNT_ID, createdAt = 0, itemCount = backupItems.size)
    }

    override suspend fun decrypt(
        content: String,
        words: List<String>,
    ): DecryptedBackup {
        if (content != "backup") throw VaultError.UnsupportedBackup()
        if (words.size != TYPED_TEST_WORDS.size) throw VaultError.InvalidRecoveryPhrase()
        if (words != TYPED_TEST_WORDS) throw VaultError.RecoveryPhraseMismatch()
        return DecryptedBackup(TEST_ACCOUNT_ID, byteArrayOf(1), backupItems)
    }
}

/** Stops endless work (code tickers) so the test can finish. */
fun ViewModel.stop() = viewModelScope.cancel()
