package com.v2ray.ang.ui.mobile.server

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import com.v2ray.ang.R
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.ui.mobile.compose.FormTextField

/**
 * Editor for SSH tunnel profiles (the HTTP-Custom-style "akun | payload | bug" config).
 *
 * Mirrors the fields a tunnel app user fills in (same set as the reference
 * HTTP-Custom-HEADERS-VPN settings.ini):
 * - Host/Port   : the SSH endpoint (port 443 there usually means the SSL/TLS edge;
 *                 TLS is chosen automatically on 443 or with the [ssl] payload marker).
 * - Username/Password: the SSH account (password auth, like sshpass in the reference).
 * - Payload     : the raw HTTP payload with the tunnel-app placeholders
 *                 ([crlf], [cr], [lf], [ua], [split], ost] (= host SSH), [port],
 *                 [user], [pass], [proxy], [proxyport], [ssl]). Empty payload = direct SSH.
 * - Proxy/Bug   : optional "host:port" edge the payload is injected into (bug host).
 *                 Empty = connect straight to the SSH host.
 */
class ServerSshActivity : BaseServerActivity() {

    override val serverConfigType: EConfigType = EConfigType.SSH

    @Composable
    override fun ScreenContent() {
        val scope = rememberCoroutineScope()
        val uiState = rememberSaveable(saver = ServerUiState.Saver) {
            ServerUiState.from(
                initialConfig = initialConfig
            )
        }.apply {
            configType = serverConfigType
        }

        ServerEditorScaffold(
            title = serverConfigType.toString(),
            onSaveClick = { saveServer(uiState) }
        ) {
            CommonBasicFields(uiState)
            SshProtocolFields(uiState)
        }
    }

    @Composable
    private fun SshProtocolFields(state: ServerUiState) {
        FormTextField(
            label = stringResource(R.string.server_lab_ssh_username),
            value = state.username,
            onValueChange = { state.username = it }
        )
        FormTextField(
            label = stringResource(R.string.server_lab_ssh_password),
            value = state.password,
            onValueChange = { state.password = it }
        )
        FormTextField(
            label = stringResource(R.string.server_lab_ssh_payload),
            value = state.sshPayload,
            onValueChange = { state.sshPayload = it },
            placeholder = stringResource(R.string.server_hint_ssh_payload),
            supportingText = stringResource(R.string.server_hint_ssh_payload_support),
            maxLines = 8
        )
        FormTextField(
            label = stringResource(R.string.server_lab_ssh_proxy),
            value = state.sshProxy,
            onValueChange = { state.sshProxy = it },
            placeholder = stringResource(R.string.server_hint_ssh_proxy),
            supportingText = stringResource(R.string.server_hint_ssh_proxy_support)
        )
    }

    override fun validateProtocolConfig(config: com.v2ray.ang.dto.entities.ProfileItem): Boolean {
        // SSH password auth needs a login name; without it the tunnel can never
        // authenticate, so block the save with a clear toast instead of letting
        // a broken profile through.
        if (config.username.isNullOrBlank()) {
            viewModel.toast(R.string.server_lab_ssh_username)
            return false
        }
        return true
    }
}
