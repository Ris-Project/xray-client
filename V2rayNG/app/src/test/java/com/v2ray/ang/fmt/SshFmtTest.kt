package com.v2ray.ang.fmt

import android.util.Base64
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.MockedStatic
import org.mockito.Mockito
import org.mockito.Mockito.mockStatic
import java.util.Base64 as JavaBase64

class SshFmtTest {

    private lateinit var mockBase64: MockedStatic<Base64>

    @BeforeEach
    fun setUp() {
        mockBase64 = mockStatic(Base64::class.java)
        mockBase64.`when`<ByteArray> {
            Base64.decode(Mockito.anyString(), Mockito.anyInt())
        }.thenAnswer { invocation ->
            val input = (invocation.arguments[0] as String).replace('+', '-').replace('/', '_')
            JavaBase64.getUrlDecoder().decode(input)
        }
        mockBase64.`when`<String> {
            Base64.encodeToString(Mockito.any(), Mockito.anyInt())
        }.thenAnswer { invocation ->
            val input = invocation.arguments[0] as ByteArray
            val flags = invocation.arguments[1] as Int
            val encoder = if ((flags and Base64.URL_SAFE) != 0) {
                JavaBase64.getUrlEncoder()
            } else {
                JavaBase64.getEncoder()
            }
            val result = encoder.encodeToString(input)
            if ((flags and Base64.NO_WRAP) != 0) {
                result.replace("\r", "").replace("\n", "")
            } else {
                result
            }
        }
    }

    @AfterEach
    fun tearDown() {
        mockBase64.close()
    }

    @Test
    fun parseValidSshWithCredentials() {
        val uri = "ssh://user:pass@1.2.3.4:22#MySSH"
        val profile = SshFmt.parse(uri)

        assertNotNull(profile)
        profile!!
        assertEquals(EConfigType.SSH, profile.configType)
        assertEquals("1.2.3.4", profile.server)
        assertEquals("22", profile.serverPort)
        assertEquals("user", profile.username)
        assertEquals("pass", profile.password)
        assertEquals("MySSH", profile.remarks)
    }

    @Test
    fun parseValidSshWithoutCredentials() {
        val uri = "ssh://1.2.3.4:22#NoAuth"
        val profile = SshFmt.parse(uri)

        assertNotNull(profile)
        profile!!
        assertEquals("1.2.3.4", profile.server)
        assertEquals("22", profile.serverPort)
        assertEquals(null, profile.username)
        assertEquals(null, profile.password)
        assertEquals("NoAuth", profile.remarks)
    }

    @Test
    fun parseValidSshWithoutPortFails() {
        // The subscription format always carries an explicit port; a missing one is invalid.
        val uri = "ssh://1.2.3.4#NoPort"
        val profile = SshFmt.parse(uri)

        assertNull(profile)
    }

    @Test
    fun parseInvalidPortReturnsNull() {
        val uri = "ssh://user:pass@ssh.example.com:0#Bad"
        val profile = SshFmt.parse(uri)

        assertNull(profile)
    }

    @Test
    fun sshUriRoundTrip() {
        val original = ProfileItem.create(EConfigType.SSH).apply {
            server = "ssh.example.com"
            serverPort = "22"
            username = "riswan"
            password = "secretpassword"
            remarks = "SSH RoundTrip"
        }

        val exportedUri = AppConfig.SSH + SshFmt.toUri(original)
        val reparsed = SshFmt.parse(exportedUri)

        assertNotNull(reparsed)
        reparsed!!
        assertEquals(original.server, reparsed.server)
        assertEquals(original.serverPort, reparsed.serverPort)
        assertEquals(original.username, reparsed.username)
        assertEquals(original.password, reparsed.password)
        assertEquals(original.remarks, reparsed.remarks)
    }
}
