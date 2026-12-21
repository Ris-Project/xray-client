# Xray Tunnel — Starter Aplikasi VPN Flutter

Starter project aplikasi client tunneling berbasis **Xray / sing-box core** untuk
Android, ditulis dengan Flutter. Aplikasi ini membungkus engine `libbox`
(sing-box core) melalui plugin [`sing_box`](https://pub.dev/packages/sing_box)
dan mendukung protokol **VLESS + Reality (+ Vision flow), VMess, Trojan,
Shadowsocks, Hysteria2, TUIC, dan WireGuard**.

> Developer: **RiswanTSM**

## Fitur

| Fitur | Keterangan |
|---|---|
| Connect / Disconnect | Tombol besar di Beranda, status live (menghubungkan/tersambung/terputus). Tombol memutus tetap bisa diklik saat status tersambung |
| Server otomatis | Daftar server terisi OTOMATIS dari config bawaan admin (`assets/default_servers.txt`) tanpa import manual |
| Statistik live | Kecepatan unduh/unggah, total trafik, jumlah koneksi, memori core |
| Import server | Tempel share link `vless://`, `vmess://`, `trojan://`, `ss://` (multi-baris), teks base64, atau URL subscription (opsional — hanya jika ingin menambah server baru) |
| Manajemen server | Pilih server aktif, connect cepat per server, hapus profil |
| Ping server | Latency HTTP HEAD melalui tunnel |
| Log engine | Viewer log live dari sing-box core + tombol bersihkan |
| Setelan | Auto-connect saat buka aplikasi, reconnect otomatis, kill switch, start on boot |
| Izin Android | Dialog izin VPN & notifikasi |
| Notifikasi foreground | Notifikasi status VPN dengan ikon khusus + tombol Stop |

## Server Otomatis Tanpa Import (untuk Admin)

Aplikasi sudah tidak memerlukan import manual oleh pengguna. Server bawaan
diambil dari file aset berikut:

```
assets/default_servers.txt
```

**Cara mengisi (dilakukan sekali oleh admin sebelum build APK):**

1. Buka `assets/default_servers.txt`.
2. Tempel share link server (satu link per baris) di bagian bawah file,
   TANPA tanda `#` di depannya. Format: `vless://`, `vmess://`, `trojan://`,
   `ss://`, `hysteria2://`, `tuic://` — atau isi base64 subscription utuh.
3. Simpan, lalu build ulang APK (`flutter build apk --split-per-abi`).

**Cara kerja di sisi pengguna:** saat aplikasi pertama dibuka dan daftar
server masih kosong, isi file tersebut otomatis di-import oleh
`VpnController._ensureDefaultServers()` (lihat `lib/services/vpn_controller.dart`)
dan link pertama langsung dijadikan server aktif — pengguna tinggal menekan
tombol connect. Jika admin sudah meng-import server di perangkat, data
tersimpan itu yang dipakai dan tidak ada yang ditimpa.

## Persyaratan

- **Flutter 3.29+** (direkomendasikan 3.50+, sudah diuji di 3.50.3 / Dart 3.14)
- **Android SDK** + JDK 17/21
- Perangkat/emulator **Android 7.0 (API 24)**
  - VPN berjalan penuh di perangkat fisik. **Di emulator, UI berjalan tapi
    tunnel tidak diuji** — gunakan perangkat fisik untuk uji connect.

## Langkah Menjalankan

```bash
# 1. Masuk ke folder project
cd xray_client_starter

# 2. Unduh dependency
flutter pub get

# 3. Hubungkan perangkat Android, lalu jalankan
flutter run

# 4. Build APK release (per ABI, agar ukuran kecil)
flutter build apk --split-per-abi
# hasil: build/app/outputs/flutter-apk/app-arm64-v8a-release.apk
```

### APK Siap Pasang (hasil build dari project ini)

Tersedia file **`XrayTunnel-arm64.apk`** (±80 MB) di folder yang sama dengan
project ini — build release resmi dari kode sumber ini, ditandatangani dengan
debug keystore sehingga bisa langsung di-install (sideload):

1. Salin APK ke HP, buka file → izinkan "install dari sumber tidak dikenal".
2. APK ini hanya untuk **arm64-v8a** (semua HP Android 7.0+ yang umum saat ini).
3. Saat pertama connect, Android akan menampilkan dialog izin VPN → pilih OK.

> Catatan build ulang: `android/gradle.properties` sengaja membatasi heap Gradle
> (1,28 GB) dan mematikan R8 agar build lancar di mesin RAM 4 GB. Di mesin
> dengan RAM 8 GB+, naikkan kembali (`-Xmx4G`, `org.gradle.workers.max=4`) untuk
> build lebih cepat, dan aktifkan `isMinifyEnabled` bila ingin APK lebih kecil.

> **Catatan ukuran:** library native `libbox` berukuran ±60 MB per ABI.
> Untuk distribusi, gunakan `flutter build appbundle` atau
> `flutter build apk --split-per-abi`, dan batasi ABI di
> `android/app/build.gradle.kts` jika perlu.

## Struktur Project

```
lib/
├── main.dart                     # Inisialisasi SingBox + navigasi 4 tab
├── services/
│   ├── vpn_controller.dart       # Wrapper ChangeNotifier + auto-import server bawaan
│   └── format.dart               # Format byte/durasi/latency
├── screens/
│   ├── home_screen.dart          # Status, tombol connect, statistik, ping, kredit developer
│   ├── servers_screen.dart       # Daftar server + dialog import link (opsional)
│   ├── logs_screen.dart          # Viewer log engine
│   └── settings_screen.dart      # Toggle setelan + izin + info core + tentang aplikasi
├── widgets/
│   └── status_theme.dart         # Pemetaan status -> label/ikon/warna
assets/
└── default_servers.txt           # Config server bawaan — DIISI ADMIN (auto-import)
test/
└── formatter_test.dart           # Unit test helper format
android/app/src/main/
├── AndroidManifest.xml           # Label "Xray Tunnel"
└── res/drawable/ic_vpn.xml       # Ikon notifikasi VPN (monochrome)
```

## Alur Kerja Aplikasi

1. `main()` memanggil `SingBox.instance.initialize()` sebelum `runApp()`.
2. Saat aplikasi dibuka, `VpnController.init()` memastikan daftar server
   terisi otomatis dari `assets/default_servers.txt` (tanpa import manual).
3. Pengguna menekan tile server → profil dijadikan aktif → `connectToServer()`.
4. Plugin menampilkan dialog izin VPN (hanya pertama kali), membangun config
   sing-box lengkap (TUN, DNS, routing), dan menjalankan tunnel.
5. Beranda menampilkan status, durasi sesi, dan statistik live dari
   `watchConnectionState()` / `watchConnectionStats()`.

## Cara Uji dengan Server Sendiri

Aplikasi butuh minimal satu server yang hidup. Lihat
[docs/server-setup.md](docs/server-setup.md) untuk panduan memasang server
**VLESS + Reality** di VPS (Ubuntu/Debian) lengkap dengan perintah `xray x25519`,
`config.json` siap pakai, dan contoh share link `vless://` untuk di-import.

Contoh bentuk link yang diterima dialog Import:

```
vless://<UUID>@<IP-SERVER>:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=<PUBLIC_KEY>&sid=<SHORT_ID>&type=tcp#ServerSaya
```

## Kustomisasi Cepat

| Yang ingin diubah | File |
|---|---|
| Nama aplikasi | `android/app/src/main/AndroidManifest.xml` (`android:label`) |
| Warna tema | `lib/main.dart` (`seedColor` pada `ColorScheme.fromSeed`) |
| Judul/isi notifikasi VPN | `lib/main.dart` (`SingBoxAndroidOptions`) |
| Application ID | `android/app/build.gradle.kts` (`applicationId`) |
| Protokol tambahan (XHTTP, dst.) | `pubspec.yaml` → `sing_box: core: lx` (fork sing-box-lx) |

## Catatan Penting

- **iOS**: butuh Apple Developer berbayar ($99/tahun) + Network Extension.
  Jalankan `dart run sing_box:setup_ios` di dalam project setelah
  `flutter build ios --config-only`. Lihat `doc/ios.md` di repo plugin.
- **Google Play**: aplikasi VPN wajib mengikuti kebijakan VPN Google Play
  (deklarasi fungsi VPN, penanganan data, dsb).
- **Lisensi**: plugin `sing_box` dan core sing-box menggunakan lisensi
  MIT/Silk. Xray-core (server) berlisensi MPL 2.0.
- **Kepatuhan**: gunakan sesuai hukum setempat dan kebijakan ISP/penyedia VPS.
