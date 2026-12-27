package com.avatarping.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.avatarping.core.model.AppLanguage
import com.avatarping.ui.theme.AvatarPingColors

@Composable
fun AddConfigScreen(
    language: AppLanguage,
    onImportRaw: (rawText: String, groupName: String) -> String?,
    onOpenQrScanner: () -> Unit,
    onDone: () -> Unit
) {
    val isFa = language == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var rawInput by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("Default") }
    var feedback by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!content.isNullOrBlank()) {
                rawInput = content
            } else {
                feedback = if (isFa) "خواندن فایل ناموفق بود." else "Could not read selected file."
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AvatarPingColors.DeepNavy)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (isFa) "افزودن پیکربندی جدید" else "Add Configuration",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = if (isFa) "لینک‌های VLESS، VMess، Trojan، Shadowsocks، SOCKS، HTTP یا Xray JSON را وارد کنید."
            else "Paste VLESS, VMess, Trojan, Shadowsocks, SOCKS, HTTP share links or full Xray JSON.",
            style = MaterialTheme.typography.bodySmall,
            color = AvatarPingColors.TextSecondary
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val clipText = clipboard.getText()?.text
                    if (!clipText.isNullOrBlank()) rawInput = clipText
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (isFa) "از کلیپ‌بورد" else "Clipboard")
            }
            OutlinedButton(
                onClick = { filePicker.launch(arrayOf("text/*", "application/json", "*/*")) },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (isFa) "از فایل" else "Local File")
            }
            OutlinedButton(onClick = onOpenQrScanner, modifier = Modifier.weight(1f)) {
                Text(if (isFa) "اسکن QR" else "Scan QR")
            }
        }

        OutlinedTextField(
            value = groupName,
            onValueChange = { groupName = it },
            label = { Text(if (isFa) "نام گروه" else "Group Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = rawInput,
            onValueChange = { rawInput = it },
            label = { Text(if (isFa) "متن پیکربندی یا JSON" else "Configuration URI or JSON") },
            minLines = 7,
            maxLines = 16,
            modifier = Modifier.fillMaxWidth()
        )

        feedback?.let {
            Text(it, color = AvatarPingColors.ErrorRed, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(modifier = Modifier.height(6.dp))

        Button(
            onClick = {
                val err = onImportRaw(rawInput, groupName.ifBlank { "Default" })
                if (err == null) {
                    onDone()
                } else {
                    feedback = err
                }
            },
            enabled = rawInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isFa) "اعتبارسنجی و ذخیره" else "Validate & Save")
        }
    }
}
