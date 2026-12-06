package com.nour.photo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun PhotoFolderDialog(
    action: PhotoFileAction,
    folders: List<String>,
    sourceFolder: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val destinations = remember(folders, action, sourceFolder) {
        (folders + "Pictures/Nour Photo/").map { it.trimEnd('/') }.distinct()
            .filter { it.substringBefore('/') in setOf("Pictures", "DCIM") }
            .filterNot { action == PhotoFileAction.MOVE && it == sourceFolder?.trimEnd('/') }
            .sorted()
    }
    var newFolder by remember { mutableStateOf("") }
    val name = newFolder.trim()
    val newPath = "Pictures/$name"
    val validName = name.isNotEmpty() && name !in setOf(".", "..") &&
        name.none { it == '/' || it == '\\' || it.isISOControl() } &&
        (action != PhotoFileAction.MOVE || newPath != sourceFolder?.trimEnd('/'))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${action.label} photo to…") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (destinations.isNotEmpty()) {
                    LazyColumn(Modifier.heightIn(max = 220.dp)) {
                        items(destinations, key = { it }) { path ->
                            Column(
                                Modifier.fillMaxWidth().clickable { onSelect("$path/") }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(path.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge)
                                Text(path, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = newFolder,
                    onValueChange = { newFolder = it },
                    label = { Text("New album in Pictures") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect("$newPath/") }, enabled = validName) {
                Text("${action.label} to new album")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
