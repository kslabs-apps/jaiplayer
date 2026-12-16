package com.ks.jaiplayer.update

import com.ks.jaiplayer.desktop.DesktopInstaller
import java.io.File
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertFailsWith

class SignedInstallTest {
    private val keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val installer = DesktopInstaller(beforeQuit = {})

    private fun sign(bytes: ByteArray): String = Base64.getEncoder().encodeToString(
        Signature.getInstance("Ed25519").apply { initSign(keys.private); update(bytes) }.sign(),
    )

    /** Signed by a key the suite's apps do not trust: refused before anything is opened. */
    @Test fun aForeignSignatureIsRefused() {
        val file = File.createTempFile("ks-jaiplayer", ".dmg").apply { deleteOnExit() }
        val sums = "${"0".repeat(64)}  ${file.name}\n".toByteArray()
        assertFailsWith<UpdateRefused> { installer.open(file, SignedSums(sums, sign(sums))) }
    }
}
