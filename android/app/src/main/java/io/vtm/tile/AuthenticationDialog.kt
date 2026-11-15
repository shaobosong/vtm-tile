package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp

@Composable
internal fun AuthenticationForm(request: AuthenticationRequest, answer: (List<String>?) -> Unit) {
    val values = remember(request) { mutableStateListOf<String>().apply { repeat(request.prompts.size) { add("") } } }
    Text(request.title,style=MaterialTheme.typography.titleMedium)
    request.endpoint?.let { Text("${request.role.label}：$it") }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (request.message.isNotBlank()) Text(request.message)
                request.prompts.forEachIndexed { index, label ->
                    OutlinedTextField(
                        value = values[index], onValueChange = { values[index] = it }, label = { Text(label) },
                        visualTransformation = if (request.echo[index]) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = if (request.echo[index]) KeyboardOptions.Default
                            else KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        singleLine = true
                    )
                }
            }
    DisposableEffect(request){onDispose{values.clear()}}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        TextButton(onClick={answer(null)}){Text("取消连接")}
        Button(onClick={answer(values.toList())}){Text("继续")}
    }
}
