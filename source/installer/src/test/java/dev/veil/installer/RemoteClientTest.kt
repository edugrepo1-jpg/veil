package dev.veil.installer

import dev.veil.installer.remote.RemoteCert
import dev.veil.installer.remote.RemoteClient
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RemoteClientTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun disconnectedKeyboardDoesNotAcceptTextThatCouldBeLost() {
        val cert = RemoteCert(files.newFolder())
        val client = RemoteClient("unused.invalid", cert, cert.certificate, "Veil Test", "test")
        try {
            // Never start the client. This test exercises the closed editor without any TV or network.
            assertFalse(client.sendText("Busca ainda não enviada"))
        } finally {
            client.stop()
        }
    }
}
