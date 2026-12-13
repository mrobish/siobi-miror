package id.mrobis.siobi.miror.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import id.mrobis.siobi.miror.data.HostOsType
import id.mrobis.siobi.miror.data.HostProfile

/** Port hasil pindai yang khas Windows (TightVNC/UltraVNC). */
private const val WINDOWS_VNC_PORT = 5910

private val MAC_ADDRESS_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")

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
    // Platform bawaan mengikuti hasil pindai: port 5910 khas Windows,
    // jangan sampai terisi Linux Wayland.
    var osType by remember(initialHost, prefillPort) {
        mutableStateOf(
            initialHost?.osType
                ?: if (prefillPort == WINDOWS_VNC_PORT) {
                    HostOsType.WINDOWS
                } else {
                    HostOsType.LINUX_WAYLAND
                }
        )
    }
    var platformTouchedByUser by remember(initialHost, prefillPort) { mutableStateOf(false) }
    var notes by remember(initialHost) { mutableStateOf(initialHost?.notes ?: "") }
    var macAddress by remember(initialHost) { mutableStateOf(initialHost?.macAddress ?: "") }
    var password by remember(initialHost) { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var clearSavedPassword by remember(initialHost) { mutableStateOf(false) }
    var showAdvanced by remember(initialHost) {
        mutableStateOf(
            initialHost != null &&
                (initialHost.notes.isNotBlank() || initialHost.macAddress.isNotBlank())
        )
    }

    // Validasi langsung: pesan muncul di bawah kolom sesudah kolom disentuh
    // atau sesudah tombol Simpan ditekan.
    var nameTouched by remember { mutableStateOf(false) }
    var addressTouched by remember { mutableStateOf(false) }
    var portTouched by remember { mutableStateOf(false) }
    var macTouched by remember { mutableStateOf(false) }
    var saveAttempted by remember { mutableStateOf(false) }

    val parsedPort = portText.toIntOrNull()
    val nameError = if (name.trim().isEmpty()) "Nama wajib diisi." else null
    val addressError = when {
        address.trim().isEmpty() -> "Alamat IP atau hostname wajib diisi."
        address.trim().any { it.isWhitespace() } -> "Alamat tidak boleh mengandung spasi."
        else -> null
    }
    val portError = when {
        portText.isEmpty() -> "Port wajib diisi."
        parsedPort == null || parsedPort !in 1..65535 ->
            "Port harus berupa angka antara 1 sampai 65535."
        else -> null
    }
    val macError = if (macAddress.isNotBlank() && !MAC_ADDRESS_REGEX.matches(macAddress.trim())) {
        "Format MAC tidak valid. Contoh: AA:BB:CC:DD:EE:FF"
    } else {
        null
    }
    val isValid = nameError == null && addressError == null &&
        portError == null && macError == null

    val fieldShape = RoundedCornerShape(14.dp)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = if (isEditing) "Edit Host" else "Tambah Host",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        isEditing -> "Ubah alamat, platform, atau kata sandi host ini."
                        prefillAddress != null ->
                            "Alamat terisi dari hasil pindai. Periksa, beri nama, lalu simpan."
                        else -> "Isi alamat laptop yang menjalankan server VNC."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(18.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            nameTouched = true
                        },
                        label = { Text("Nama") },
                        placeholder = { Text("Mis. Laptop Kerja") },
                        singleLine = true,
                        isError = (nameTouched || saveAttempted) && nameError != null,
                        supportingText = if ((nameTouched || saveAttempted) && nameError != null) {
                            { Text(nameError.orEmpty()) }
                        } else {
                            null
                        },
                        shape = fieldShape,
                        modifier = Modifier.fillMaxWidth()
                    )

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val stackAddressAndPort = maxWidth < 340.dp
                        if (stackAddressAndPort) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                AddressField(
                                    address = address,
                                    error = addressError,
                                    showError = addressTouched || saveAttempted,
                                    shape = fieldShape,
                                    modifier = Modifier.fillMaxWidth(),
                                    onValueChange = {
                                        address = it
                                        addressTouched = true
                                    }
                                )
                                PortField(
                                    portText = portText,
                                    error = portError,
                                    showError = portTouched || saveAttempted,
                                    shape = fieldShape,
                                    modifier = Modifier.fillMaxWidth(),
                                    onValueChange = { value ->
                                        portText = value
                                        portTouched = true
                                        if (!isEditing && !platformTouchedByUser &&
                                            value.toIntOrNull() == WINDOWS_VNC_PORT
                                        ) {
                                            osType = HostOsType.WINDOWS
                                        }
                                    }
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AddressField(
                                    address = address,
                                    error = addressError,
                                    showError = addressTouched || saveAttempted,
                                    shape = fieldShape,
                                    modifier = Modifier.weight(2.2f),
                                    onValueChange = {
                                        address = it
                                        addressTouched = true
                                    }
                                )
                                PortField(
                                    portText = portText,
                                    error = portError,
                                    showError = portTouched || saveAttempted,
                                    shape = fieldShape,
                                    modifier = Modifier.weight(1f),
                                    onValueChange = { value ->
                                        portText = value
                                        portTouched = true
                                        if (!isEditing && !platformTouchedByUser &&
                                            value.toIntOrNull() == WINDOWS_VNC_PORT
                                        ) {
                                            osType = HostOsType.WINDOWS
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Platform",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            HostOsType.entries.forEach { option ->
                                val selected = osType == option
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        osType = option
                                        platformTouchedByUser = true
                                    },
                                    label = {
                                        Text(
                                            text = option.shortLabel,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    leadingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor =
                                            MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor =
                                            MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedLeadingIconColor =
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }
                        if (!isEditing && prefillPort == WINDOWS_VNC_PORT) {
                            Text(
                                text = "Port 5910 terdeteksi, platform diisi Windows. " +
                                    "Ubah bila servernya bukan Windows.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            if (it.isNotEmpty()) clearSavedPassword = false
                        },
                        label = { Text("Kata Sandi") },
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
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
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
                                    "Kosongkan jika tidak ingin mengubah sandi. " +
                                        "Tersimpan terenkripsi di Keystore " +
                                        "(maks. 8 karakter untuk VNC Authentication standar)."
                                } else {
                                    "Disimpan terenkripsi di Android Keystore. " +
                                        "Maks. 8 karakter dipakai oleh VNC Authentication standar."
                                }
                            )
                        },
                        shape = fieldShape,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isEditing && initialHost?.hasSavedPassword == true) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    clearSavedPassword = !clearSavedPassword
                                    if (clearSavedPassword) password = ""
                                }
                                .padding(vertical = 2.dp)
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

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Lanjutan",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Catatan dan alamat MAC Wake-on-LAN",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (showAdvanced) {
                                Icons.Outlined.ExpandLess
                            } else {
                                Icons.Outlined.ExpandMore
                            },
                            contentDescription = if (showAdvanced) {
                                "Tutup bagian lanjutan"
                            } else {
                                "Buka bagian lanjutan"
                            },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Catatan (opsional)") },
                                placeholder = { Text("Mis. wayvnc di rumah") },
                                maxLines = 2,
                                shape = fieldShape,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = macAddress,
                                onValueChange = {
                                    macAddress = it
                                    macTouched = true
                                },
                                label = { Text("Alamat MAC Wake-on-LAN (opsional)") },
                                placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                                singleLine = true,
                                isError = (macTouched || saveAttempted) && macError != null,
                                supportingText = {
                                    Text(
                                        if ((macTouched || saveAttempted) && macError != null) {
                                            macError.orEmpty()
                                        } else {
                                            "Diisi bila host ingin dibangunkan dari aplikasi."
                                        }
                                    )
                                },
                                shape = fieldShape,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Batal", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            saveAttempted = true
                            if (macError != null) showAdvanced = true
                            if (isValid && parsedPort != null) {
                                val trimmedName = name.trim()
                                val trimmedAddress = address.trim()
                                val profile = (
                                    initialHost ?: HostProfile(
                                        name = trimmedName,
                                        address = trimmedAddress
                                    )
                                    ).copy(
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
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Simpan",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddressField(
    address: String,
    error: String?,
    showError: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = address,
        onValueChange = onValueChange,
        label = { Text("IP / Hostname") },
        placeholder = { Text("192.168.1.10") },
        singleLine = true,
        isError = showError && error != null,
        supportingText = if (showError && error != null) {
            { Text(error.orEmpty()) }
        } else {
            null
        },
        shape = shape,
        modifier = modifier
    )
}

@Composable
private fun PortField(
    portText: String,
    error: String?,
    showError: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = portText,
        onValueChange = { value ->
            onValueChange(value.filter { it.isDigit() }.take(5))
        },
        label = { Text("Port") },
        singleLine = true,
        isError = showError && error != null,
        supportingText = if (showError && error != null) {
            { Text(error.orEmpty()) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = shape,
        modifier = modifier
    )
}
