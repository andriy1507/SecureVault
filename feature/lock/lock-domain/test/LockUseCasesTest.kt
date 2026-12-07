package dev.spaceapps.secvault.feature.lock.domain.usecase

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.testing.FakeVaultKeysRepository
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class LockUseCasesTest {
    private val keys = FakeVaultKeysRepository(LockState.Locked)

    @Test
    fun unlockAndLockChangeObservedState() =
        runTest {
            val state = ObserveLockStateUseCase(keys)()
            UnlockVaultUseCase(keys)()
            assertEquals(LockState.Unlocked, state.value)
            LockVaultUseCase(keys)()
            assertEquals(LockState.Locked, state.value)
        }

    @Test
    fun unlockErrorsReachTheCaller() =
        runTest {
            keys.unlockError = VaultError.KeyInvalidated()
            assertFailsWith<VaultError.KeyInvalidated> { UnlockVaultUseCase(keys)() }
            assertEquals(LockState.Locked, keys.lockState.value)
        }

    @Test
    fun refreshReadsStorage() =
        runTest {
            RefreshLockStateUseCase(keys)()
            assertEquals(1, keys.refreshCalls)
        }

    @Test
    fun accountIdIsNullWithoutVault() =
        runTest {
            assertEquals(TEST_ACCOUNT_ID, GetAccountIdUseCase(keys)())
            keys.accountId = null
            assertNull(GetAccountIdUseCase(keys)())
        }
}
