package dev.spaceapps.secvault.feature.vault.presentation.scan

import dev.spaceapps.secvault.core.testing.collectEffects
import dev.spaceapps.secvault.core.testing.runViewModelTest
import dev.spaceapps.secvault.feature.vault.domain.usecase.ParseScannedCodeUseCase
import dev.spaceapps.secvault.feature.vault.presentation.FakeTotpGenerator
import dev.spaceapps.secvault.feature.vault.presentation.scan.ScanCodeContract.Effect
import dev.spaceapps.secvault.feature.vault.presentation.scan.ScanCodeContract.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScanCodeViewModelTest {
    private val uri = "otpauth://totp/GitHub:octo?secret=JBSWY3DPEHPK3PXP&issuer=GitHub"

    private fun viewModel() = ScanCodeViewModel(ParseScannedCodeUseCase(FakeTotpGenerator(uri, "JBSWY3DPEHPK3PXP")))

    @Test
    fun otpUriPrefillsIssuerAndAccount() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Scanned(uri))
            assertEquals(listOf<Effect>(Effect.Found(CodePrefill("GitHub", "octo", uri))), effects)
            assertFalse(vm.state.value.isChecking)
        }

    @Test
    fun bareSecretPrefillsOnlyTheSecret() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Scanned("JBSWY3DPEHPK3PXP"))
            assertEquals(listOf<Effect>(Effect.Found(CodePrefill("", "", "JBSWY3DPEHPK3PXP"))), effects)
        }

    @Test
    fun otherQrCodesRestartScanning() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.Scanned("https://example.com"))
            assertTrue(vm.state.value.notAnOtpCode)
            assertFalse(vm.state.value.isChecking)
            assertEquals(listOf<Effect>(Effect.ScanAgain), effects)
        }

    @Test
    fun torchManualEntryAndClose() =
        runViewModelTest {
            val vm = viewModel()
            val effects = collectEffects(vm)
            vm.onIntent(Intent.ToggleTorch)
            assertTrue(vm.state.value.torchOn)
            vm.onIntent(Intent.ToggleTorch)
            assertFalse(vm.state.value.torchOn)
            vm.onIntent(Intent.EnterManually)
            vm.onIntent(Intent.Close)
            assertEquals(listOf(Effect.EnterManually, Effect.Close), effects)
        }

    @Test
    fun prefillNeverPrintsTheSecret() {
        assertFalse("JBSWY3DPEHPK3PXP" in CodePrefill("GitHub", "octo", "JBSWY3DPEHPK3PXP").toString())
    }
}
