package dev.spaceapps.secvault.core.testing

import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.domain.model.VaultCreation
import dev.spaceapps.secvault.core.domain.repository.VaultKeysRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** Test words only: not a real recovery phrase. */
val TEST_RECOVERY_WORDS: List<String> = List(24) { "word$it" }

const val TEST_ACCOUNT_ID = "TEST-0000-0000-0001"

/**
 * In-memory [VaultKeysRepository]. Set a `*Error` to make that call throw; counters record calls.
 * No real keys: [createVault] returns [TEST_RECOVERY_WORDS].
 */
class FakeVaultKeysRepository(
    initialState: LockState = LockState.Locked,
    var accountId: String? = TEST_ACCOUNT_ID,
) : VaultKeysRepository {
    override val lockState = MutableStateFlow(initialState)

    var deviceSecure = true
    var pendingVault = false

    var unlockError: Throwable? = null
    var createError: Throwable? = null
    var resumeError: Throwable? = null
    var completeError: Throwable? = null
    var restoreError: Throwable? = null
    var accountIdError: Throwable? = null
    var deleteError: Throwable? = null

    /** When set, [unlock] waits for it: models the OS prompt being on screen. */
    var unlockGate: CompletableDeferred<Unit>? = null

    var refreshCalls = 0
    var unlockCalls = 0
    var lockCalls = 0
    var deleteCalls = 0
    var completeCalls = 0

    /** Arguments of the last [restoreVault] call. */
    var restoredWords: List<String>? = null
    var restoredAccountId: String? = null

    override suspend fun refresh() {
        refreshCalls++
    }

    override fun isDeviceSecure() = deviceSecure

    override suspend fun createVault(): VaultCreation {
        createError?.let { throw it }
        pendingVault = true
        return VaultCreation(accountId ?: TEST_ACCOUNT_ID, TEST_RECOVERY_WORDS)
    }

    override suspend fun hasPendingVault() = pendingVault

    override suspend fun resumePendingVault(): VaultCreation {
        resumeError?.let { throw it }
        return VaultCreation(accountId ?: TEST_ACCOUNT_ID, TEST_RECOVERY_WORDS)
    }

    override suspend fun completeOnboarding() {
        completeError?.let { throw it }
        completeCalls++
        pendingVault = false
        lockState.value = LockState.Unlocked
    }

    override suspend fun restoreVault(
        words: List<String>,
        accountId: String,
        recoveryBlob: ByteArray,
        populate: suspend () -> Unit,
    ) {
        restoreError?.let { throw it }
        restoredWords = words
        restoredAccountId = accountId
        populate()
        this.accountId = accountId
        lockState.value = LockState.Unlocked
    }

    override suspend fun unlock() {
        unlockCalls++
        unlockGate?.await()
        unlockError?.let { throw it }
        lockState.value = LockState.Unlocked
    }

    override suspend fun accountId(): String? {
        accountIdError?.let { throw it }
        return accountId
    }

    override suspend fun deleteVault() {
        deleteError?.let { throw it }
        deleteCalls++
        accountId = null
        lockState.value = LockState.NoVault
    }

    override fun lock() {
        lockCalls++
        if (lockState.value == LockState.Unlocked) lockState.value = LockState.Locked
    }
}
