package id.mrobis.siobi.miror.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.mrobis.siobi.miror.data.HostOsType
import id.mrobis.siobi.miror.data.HostProfile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HostEditorDialog(
    initialHost: HostProfile?,
    prefillAddress: String? = null,
    prefillPort: Int? = null,
    onDismiss: () -> Unit,
    onSave: (profile: HostProfile, newPassword: String?, clearSavedPassword: Boolean) -> Unit
) {
    val isEditing = initialHost != null
    var name by remember(initialHost, prefillAddress) { mutableStateOf(initialHost?.name ?: "") }
    var address by remember(initialHost, prefillAddress) {
        mutableStateOf(initialHost?.address ?: prefillAddress.orEmpty())
    }
    var portText by remember(initialHost, prefillPort) {
        mutableStateOf(
            (initialHost?.port ?: prefillPort ?: HostProfile.DEFAULT_VNC_PORT).toString()
        )
    }
    var osType by remember(initialHost) {
        mutableStateOf(initialHost?.osType ?: HostOsType.LINUX_WAYLAND)
    }
    var notes by remember(initialHost) { mutableStateOf(initialHost?.notes ?: "") }
    var macAddress by remember(initialHost) { mutableStateOf(initialHost?.macAddress ?: "") }
    var password by remember(initialHost) { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var clearSavedPassword by remember(initialHost) { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) "Ubah Host" else "Tambah Host Baru",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackAddressAndPort = maxWidth < 340.dp

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            errorText = null
                        },
                        label = { Text("Nama Host") },
                        placeholder = { Text("Mis. Laptop Kerja Linux") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (stackAddressAndPort) {
                        OutlinedTextField(
                            value = address,
                            onValueChange = {
                                address = it
                                errorText = null
                            },
                            label = { Text("IP / Hostname") },
                            placeholder = { Text("192.168.1.10 atau 100.x.y.z") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { value ->
                                portText = value.filter { it.isDigit() }.take(5)
                                errorText = null
                            },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = address,
                                onValueChange = {
                                    address = it
                                    errorText = null
                                },
                                label = { Text("IP / Hostname") },
                                placeholder = { Text("192.168.1.10 / 100.x.y.z") },
                                singleLine = true,
                                modifier = Modifier.weight(2.2f)
                            )
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { value ->
                                    portText = value.filter { it.isDigit() }.take(5)
                                    errorText = null
                                },
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Platform Server",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            HostOsType.entries.forEach { option ->
                                FilterChip(
                                    selected = osType == option,
                                    onClick = { osType = option },
                                    label = {
                                        Text(
                                            text = option.shortLabel,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Catatan (opsional)") },
                        placeholder = { Text("Mis. Hyprland wayvnc di rumah") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = macAddress,
                        onValueChange = { macAddress = it },
                        label = { Text("Alamat MAC untuk Wake-on-LAN (opsional)") },
                        placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            if (it.isNotEmpty()) clearSavedPassword = false
                        },
                        label = { Text("Kata Sandi VNC") },
                        placeholder = {
                            Text(
                                if (isEditing && initialHost?.hasSavedPassword == true) {
                                    "Kosongkan agar tetap sama"
                                } else {
                                    "Opsional jika tanpa sandi"
                                }
                            )
                        },
                        singleLine = true,
                        enabled = !clearSavedPassword,
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (passwordVisible) {
                                        "Sembunyikan kata sandi"
                                    } else {
                                        "Tampilkan kata sandi"
                                    }
                                )
                            }
                        },
                        supportingText = {
                            Text(
                                if (isEditing && initialHost?.hasSavedPassword == true) {
                                    "Kosongkan jika tidak ingin mengubah sandi. Tersimpan terenkripsi di Keystore (maks. 8 karakter untuk VNC Authentication standar)."
                                } else {
                                    "Disimpan terenkripsi di Android Keystore. Maks. 8 karakter dipakai oleh VNC Authentication standar."
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isEditing && initialHost?.hasSavedPassword == true) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = clearSavedPassword,
                                onCheckedChange = { checked ->
                                    clearSavedPassword = checked
                                    if (checked) password = ""
                                }
                            )
                            Text(
                                text = "Hapus kata sandi tersimpan",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }

                    if (errorText != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = errorText!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedAddress = address.trim()
                    val parsedPort = portText.toIntOrNull()
                    when {
                        trimmedName.isEmpty() -> {
                            errorText = "Nama host tidak boleh kosong."
                        }
                        trimmedAddress.isEmpty() -> {
                            errorText = "Alamat IP atau hostname wajib diisi."
                        }
                        parsedPort == null || parsedPort !in 1..65535 -> {
                            errorText = "Port harus berupa angka antara 1 sampai 65535."
                        }
                        else -> {
                            val profile = (initialHost ?: HostProfile(name = trimmedName, address = trimmedAddress)).copy(
                                name = trimmedName,
                                address = trimmedAddress,
                                port = parsedPort,
                                osType = osType,
                                notes = notes.trim(),
                                macAddress = macAddress.trim()
                            )
                            onSave(
                                profile,
                                password.takeIf { it.isNotEmpty() },
                                clearSavedPassword
                            )
                        }
                    }
                }
            ) {
                Text("Simpan", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", maxLines = 1, softWrap = false)
            }
        }
    )
}
