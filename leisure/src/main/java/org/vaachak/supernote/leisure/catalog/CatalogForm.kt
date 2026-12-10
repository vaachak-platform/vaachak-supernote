package org.vaachak.supernote.leisure.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.vaachak.supernote.core.ui.EinkOutlinedButton
import org.vaachak.supernote.core.ui.EinkPrimaryButton
import java.io.IOException

/**
 * Add or change one of the reader's own catalogs. When changing one, an empty password field keeps
 * the saved password. [onSave] throws [IllegalArgumentException] or [IOException] with a reason to show.
 */
@Composable
fun CatalogForm(
    editing: CatalogEditing,
    onSave: (title: String, url: String, username: String, password: String?) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val existing = editing.catalog
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var url by remember { mutableStateOf(existing?.url ?: "https://") }
    var username by remember { mutableStateOf(existing?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val keepsPassword = existing?.username != null

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(if (existing == null) "Add catalog" else "Edit catalog", style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold)
        Text("Any OPDS catalog over https://, such as Calibre's content server or COPS.", style = MaterialTheme.typography.bodyMedium)
        FormField("Name", title, { title = it })
        FormField("Address", url, { url = it }, KeyboardOptions(keyboardType = KeyboardType.Uri))
        FormField("User name (optional)", username, { username = it })
        OutlinedTextField(
            value = password, onValueChange = { password = it }, singleLine = true,
            label = { Text(if (keepsPassword) "Password (leave empty to keep)" else "Password") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Password" },
            colors = einkFieldColors()
        )
        Text("The password is stored encrypted on this Supernote and only sent to this catalog's own address.",
            style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EinkPrimaryButton("Save", {
                error = try {
                    onSave(title, url, username, password.ifEmpty { if (keepsPassword) null else "" })
                    null
                } catch (e: IllegalArgumentException) {
                    e.message
                } catch (e: IOException) {
                    e.message
                }
            })
            EinkOutlinedButton("Cancel", onCancel)
        }
    }
}

@Composable
private fun FormField(label: String, value: String, onChange: (String) -> Unit, keyboard: KeyboardOptions = KeyboardOptions.Default) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Text(label) },
        keyboardOptions = keyboard,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        colors = einkFieldColors()
    )
}
