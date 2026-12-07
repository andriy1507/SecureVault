package dev.spaceapps.secvault.feature.lock.presentation

import dev.spaceapps.secvault.core.domain.error.VaultError
import dev.spaceapps.secvault.core.domain.model.LockState
import dev.spaceapps.secvault.core.testing.FakeVaultKeysRepository
import dev.spaceapps.secvault.core.testing.TEST_ACCOUNT_ID
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.lock.domain.usecase.GetAccountIdUseCase
import dev.spaceapps.secvault.feature.lock.domain.usecase.UnlockVaultUseCase
import dev.spaceapps.secvault.feature.lock.presentation.LockContract.Error
import dev.spaceapps.secvault.feature.lock.presentation.LockContract.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred

class LockViewModelTest {
    private val keys = FakeVaultKeysRepository(LockState.Locked)

    private fun viewModel() = LockViewModel(UnlockVaultUseCase(keys), GetAccountIdUseCase(keys))

    @Test
    fun loadsAccountIdOnStart() =
        runViewModelTest {
            assertEquals(TEST_ACCOUNT_ID, viewModel().state.value.accountId)
        }

    @Test
    fun accountIdFailureLeavesItEmpty() =
        runViewModelTest {
            keys.accountIdError = IllegalStateException("storage")
            assertNull(viewModel().state.value.accountId)
        }

    @Test
    fun successfulUnlock() =
        runViewModelTest {
            val vm = viewModel()
            vm.onIntent(Intent.Unlock)
            assertEquals(LockState.Unlocked, keys.lockState.value)
            assertFalse(vm.state.value.isUnlocking)
            assertNull(vm.state.value.error)
        }

    @Test
    fun cancelledPromptShowsNoError() =
        runViewModelTest {
            keys.unlockError = VaultError.AuthCancelled()
            val vm = viewModel()
            vm.onIntent(Intent.Unlock)
            assertFalse(vm.state.value.isUnlocking)
            assertNull(vm.state.value.error)
        }

    @Test
    fun invalidatedKeyBlocksFurtherUnlocks() =
        runViewModelTest {
            keys.unlockError = VaultError.KeyInvalidated()
            val vm = viewModel()
            vm.onIntent(Intent.Unlock)
            assertEquals(Error.KeyInvalidated, vm.state.value.error)
            assertTrue(vm.state.value.keyInvalidated)

            vm.onIntent(Intent.Unlock)
            assertEquals(1, keys.unlockCalls)
        }

    @Test
    fun otherFailuresAreReported() =
        runViewModelTest {
            keys.unlockError = VaultError.AuthFailed("lockout")
            val vm = viewModel()
            vm.onIntent(Intent.Unlock)
            assertTrue(vm.state.value.error is Error.Failed)
            assertFalse(vm.state.value.isUnlocking)
        }

    @Test
    fun secondTapWhilePromptIsOpenIsIgnored() =
        runViewModelTest {
            val gate = CompletableDeferred<Unit>()
            keys.unlockGate = gate
            val vm = viewModel()
            vm.onIntent(Intent.Unlock)
            assertTrue(vm.state.value.isUnlocking)
            vm.onIntent(Intent.Unlock)
            assertEquals(1, keys.unlockCalls)

            gate.complete(Unit)
            assertFalse(vm.state.value.isUnlocking)
        }
}
