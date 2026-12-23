package com.v2ray.ang.ui.mobile.main.component

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.util.Utils

/** WhatsApp admin contact for BaseTunnel support. */
private const val WA_ADMIN_URL = "https://wa.me/6285888801241"
private const val WA_ADMIN_NUMBER_DISPLAY = "+62 858-8880-1241"
private val WaGreen = Color(0xFF25D366)

/**
 * The "WA Admin" tab: admin WhatsApp contact. One tap opens the chat with the
 * BaseTunnel admin through the wa.me deep link, which routes to the WhatsApp app
 * (or the browser fallback if WhatsApp is not installed).
 */
@Composable
fun WaAdminScreen(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(WaGreen.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_whatsapp_24dp),
                contentDescription = null,
                tint = WaGreen,
                modifier = Modifier.size(48.dp)
            )
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.wa_admin_header),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.wa_admin_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(24.dp))

        // Admin contact card: name, number and a copy-to-clipboard action.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_whatsapp_24dp),
                    contentDescription = null,
                    tint = WaGreen,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.wa_admin_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = WA_ADMIN_NUMBER_DISPLAY,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = { copyAdminNumber(context) }
                ) {
                    Text(stringResource(R.string.wa_admin_copy))
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Button(
            onClick = { Utils.openUri(context, WA_ADMIN_URL) },
            colors = ButtonDefaults.buttonColors(
                containerColor = WaGreen,
                contentColor = Color(0xFF083A22)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_whatsapp_24dp),
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.wa_admin_chat_button),
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

/** Copies the admin WhatsApp number so it can be pasted anywhere. */
private fun copyAdminNumber(context: Context) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(
        ClipData.newPlainText(WA_ADMIN_NUMBER_DISPLAY, WA_ADMIN_NUMBER_DISPLAY)
    )
    Toast.makeText(context, R.string.wa_admin_copied, Toast.LENGTH_SHORT).show()
}
