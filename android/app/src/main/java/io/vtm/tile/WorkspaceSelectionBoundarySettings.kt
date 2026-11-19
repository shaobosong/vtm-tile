package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable internal fun WorkspaceSelectionBoundarySettings(history: SettingsDraftHistory) {
    Column(Modifier.fillMaxWidth().testTag("selection-boundary-settings"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("选词边界", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { history.edit { it.copy(terminalSelectionExtraDelimiters = "") } },
                modifier = Modifier.testTag("selection-boundary-reset")) { Text("恢复默认") }
        }
        Text("空格（始终启用）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = history.current.terminalSelectionExtraDelimiters,
            onValueChange = { value -> history.edit { it.copy(terminalSelectionExtraDelimiters = value) } },
            label = { Text("额外分隔字符") },
            placeholder = { Text("例如：/:") },
            supportingText = { Text("每个字符分别作为边界，空格始终保留") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().testTag("selection-boundary-input")
        )
    }
}
