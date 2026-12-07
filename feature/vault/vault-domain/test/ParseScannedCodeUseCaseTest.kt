package dev.spaceapps.secvault.feature.vault.domain.usecase

import dev.spaceapps.secvault.feature.vault.domain.FakeTotpGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest

class ParseScannedCodeUseCaseTest {
    private val uri = "otpauth://totp/Example:me@example.com?secret=JBSWY3DPEHPK3PXP&issuer=Example"
    private val parse = ParseScannedCodeUseCase(FakeTotpGenerator("JBSWY3DPEHPK3PXP", uri))

    @Test
    fun otpAuthUriWithValidSecretKeepsWholeUri() =
        runTest {
            val info = assertIs<ScannedCode.Otp>(parse(" $uri ")).info
            assertEquals(uri, info.secret) // the URI keeps digits/period settings
            assertEquals("Example", info.issuer)
            assertEquals("me@example.com", info.account)
        }

    @Test
    fun otpAuthUriWithBadSecretIsRejected() =
        runTest {
            assertEquals(ScannedCode.NotAnOtpCode, parse("otpauth://totp/Example?secret=NOPE"))
        }

    @Test
    fun hotpAndBrokenUrisAreRejected() =
        runTest {
            assertEquals(ScannedCode.NotAnOtpCode, parse("otpauth://hotp/Example?secret=JBSWY3DPEHPK3PXP"))
            assertEquals(ScannedCode.NotAnOtpCode, parse("otpauth://"))
        }

    @Test
    fun bareSecretIsTrimmed() =
        runTest {
            assertEquals(ScannedCode.BareSecret("JBSWY3DPEHPK3PXP"), parse("  JBSWY3DPEHPK3PXP \n"))
        }

    @Test
    fun otherTextIsNotAnOtpCode() =
        runTest {
            assertEquals(ScannedCode.NotAnOtpCode, parse("https://example.com"))
        }

    @Test
    fun bareSecretNeverPrintsTheSecret() {
        assertEquals("BareSecret", ScannedCode.BareSecret("JBSWY3DPEHPK3PXP").toString())
    }
}
