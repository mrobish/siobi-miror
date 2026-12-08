package id.mrobis.siobi.miror.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerGuideScreen(
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Panduan Server VNC",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Kembali"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Keamanan Jaringan Wajib Diperhatikan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Gunakan siobi miror hanya melalui jaringan lokal (LAN / Wi-Fi rumah) atau jaringan privat Tailscale. " +
                                    "JANGAN PERNAH membuka atau melakukan port forwarding port VNC (5900) ke internet publik, karena protokol VNC standar tidak mengenkripsi seluruh tampilan layar.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            item {
                GuideSectionCard(
                    title = "1. Windows (TightVNC Server atau UltraVNC Server)",
                    steps = listOf(
                        "Pasang TightVNC Server atau UltraVNC Server di laptop Windows.",
                        "Atur Primary Password (kata sandi VNC, 6–8 karakter) saat pemasangan atau di pengaturan server.",
                        "Pastikan port bawaan 5900 aktif dan sesi shared diizinkan.",
                        "Di Windows Firewall, izinkan port TCP 5900 hanya untuk jaringan Privat atau antarmuka Tailscale.",
                        "Gunakan tombol Pindai Jaringan di Wi-Fi yang sama, atau masukkan IP LAN / IP Tailscale (100.x.y.z) secara manual."
                    ),
                    codeSnippet = "Port bawaan: 5900\nKeamanan: VNC Authentication (kata sandi)"
                )
            }

            item {
                GuideSectionCard(
                    title = "2. Linux Wayland / Hyprland (wayvnc)",
                    steps = listOf(
                        "Pasang paket wayvnc pada distro Linux Anda.",
                        "Aktifkan autentikasi kata sandi di ~/.config/wayvnc/config (atau ikat khusus ke IP LAN/Tailscale).",
                        "Jalankan wayvnc pada IP LAN atau Tailscale agar tidak terbuka ke antarmuka publik."
                    ),
                    codeSnippet = "# Contoh ~/.config/wayvnc/config\n" +
                        "enable_auth=true\n" +
                        "username=bos\n" +
                        "password=sandianda\n\n" +
                        "# Jalankan pada IP Wi-Fi lokal atau Tailscale\n" +
                        "wayvnc 192.168.1.20 5900"
                )
            }

            item {
                GuideSectionCard(
                    title = "3. Linux X11 (x11vnc)",
                    steps = listOf(
                        "Pasang x11vnc lalu buat berkas kata sandi VNC sekali saja.",
                        "Jalankan x11vnc dengan opsi -usepw, -forever, -shared, dan batasi alamat listen ke LAN/Tailscale."
                    ),
                    codeSnippet = "# Buat kata sandi VNC sekali saja\n" +
                        "x11vnc -storepasswd\n\n" +
                        "# Jalankan server X11 VNC (ganti IP dengan IP LAN / Tailscale)\n" +
                        "x11vnc -display :0 -usepw -forever -shared -rfbport 5900 -listen 100.x.y.z"
                )
            }

            item {
                GuideSectionCard(
                    title = "4. Multi-Touch, Mode Gestur, Kursor, dan Keyboard",
                    steps = listOf(
                        "Multi-touch 2 jari (berlaku di semua mode): cubit 2 jari untuk zoom (1x–5x) dan geser tampilan saat zoom; ketuk 2 jari untuk klik kanan; geser 2 jari sejajar naik/turun untuk scroll vertikal dan kiri/kanan untuk scroll horizontal.",
                        "Titik aksi 2 jari: di mode Sentuh dan Gulir, klik kanan dan scroll terjadi di titik tengah kedua jari; di mode Mouse, aksi terjadi di posisi kursor.",
                        "Mode Sentuh (bawaan): ketuk 1 jari = klik kiri, tahan 1 jari (±0,5 detik) = klik kanan, seret 1 jari = drag klik kiri.",
                        "Mode Mouse (trackpad): seret 1 jari = gerakkan kursor relatif, ketuk 1 jari = klik kiri di kursor, tahan 1 jari atau ketuk 2 jari = klik kanan.",
                        "Mode Gulir: seret 1 jari vertikal = scroll wheel (arah alami layar sentuh), ketuk = klik kiri, tahan = klik kanan.",
                        "Batas protokol VNC: VNC hanya membawa satu pointer mouse ke laptop, jadi multi-touch asli di dalam aplikasi PC (cubit zoom di aplikasi laptop atau gestur 3–4 jari Windows/Hyprland) tidak bisa diteruskan lewat VNC. Multi-touch di tablet dipakai untuk mengendalikan tampilan (zoom/geser) dan mouse (klik kanan & scroll).",
                        "Kursor mouse tampil di posisi pointer terakhir (memakai bentuk kursor dari server atau penanda lokal), layar dijaga tetap menyala selama terhubung, dan tombol ? di bilah atas selalu tersedia untuk ringkasan gestur."
                    ),
                    codeSnippet = null
                )
            }
        }
    }
}

@Composable
private fun GuideSectionCard(
    title: String,
    steps: List<String>,
    codeSnippet: String?
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            steps.forEachIndexed { idx, step ->
                Text(
                    text = "${idx + 1}. $step",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (codeSnippet != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = codeSnippet,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
            }
        }
    }
}
