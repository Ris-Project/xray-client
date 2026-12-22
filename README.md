# SuryaTunnel — Aplikasi Tunnel SSH / V2Ray / Xray (Flutter)

Aplikasi client tunneling Android bergaya **SuryaTunnel**, ditulis dengan
Flutter dan membungkus engine `libbox` (sing-box core) melalui plugin
[`sing_box`](https://pub.dev/packages/sing_box). Mendukung protokol
**VLESS + Reality (+ Vision flow), VMess, Trojan, Shadowsocks, Hysteria2,
TUIC, dan WireGuard**.

> Developer: **RiswanTSM**

## Tampilan & Logika (Gaya SuryaTunnel)

UI dan alur kerja aplikasi mengikuti aplikasi tunnel khas Indonesia:

- **Beranda**: status besar `DISCONNECTED / CONNECTING / CONNECTED`,
  tombol power bulat besar dengan cincin glow, timer sesi, kartu server
  aktif + ping, kecepatan Download / Upload / Total, tombol Connect dan
  pintasan Log.
- **Drawer menu** (hamburger kiri atas): Home, Config, Log, Settings,
  About.
- **Config**: daftar server/protokol, tombol **Import clipboard** dan
  **Tempel manual** (share link `vless://`, `vmess://`, `trojan://`, `ss://`,
  `hysteria2://`, `tuic://` — satu link per baris atau base64 subscription),
  tombol **Ping semua** dengan chip latency berwarna
  (hijau ≤ 150 ms, kuning ≤ 300 ms, merah di atasnya), tombol
  **Update server** (tarik daftar terbaru dari admin), pilih server aktif,
  connect cepat, dan hapus config.
- **Log**: log live dari sing-box core dengan format bersih
  `[HH:MM:SS] pesan` + tombol bersihkan.
- **Settings**: connect otomatis saat aplikasi dibuka, reconnect otomatis,
  start on boot, kill switch, tile Quick Settings, izin VPN & notifikasi,
  dan info optimasi (DNS Cloudflare, paksa IPv4, blokir QUIC).
- **About**: identitas aplikasi, info engine, dan cara pakai.

## Fitur Teknis

| Fitur | Keterangan |
|---|---|
| Connect / Disconnect | Tombol besar di Beranda, status live. Tombol memutus tetap bisa diklik saat status tersambung |
| Server otomatis | Daftar server terisi OTOMATIS dari config bawaan admin (`assets/default_servers.txt`) tanpa import manual |
| Update server otomatis | Setiap aplikasi dibuka, daftar diperbarui dari `remoteServersUrl` (file di repo GitHub) — admin cukup edit file, pengguna tanpa install ulang |
| Import config manual | Import clipboard / tempel manual (share link multi-baris, base64, subscription) |
| Ping semua server | Ukuran latency semua profil sekaligus (TCP handshake saat tunnel mati, proxy HEAD saat tersambung) |
| Statistik live | Kecepatan unduh/unggah, total trafik, durasi sesi |
| Log engine | Viewer log live dari sing-box core + tombol bersihkan |
| Setelan | Auto-connect, reconnect otomatis, kill switch, quick settings tile, start on boot |
| Izin Android | Dialog izin VPN & notifikasi |
| Notifikasi foreground | Notifikasi status VPN "SuryaTunnel" dengan ikon khusus + tombol Stop |

## Server Otomatis (untuk Admin)

Server bawaan diambil dari file aset berikut:

```
assets/default_servers.txt
```

**Cara mengisi (dilakukan sekali oleh admin sebelum build APK):**

1. Buka `assets/default_servers.txt`.
2. Tempel share link server (satu link per baris) di bagian bawah file,
   TANPA tanda `#` di depannya.
3. Commit & push — GitHub Actions otomatis membangun APK baru
   (lihat bagian Build Otomatis). Aplikasi yang sudah terpasang juga
   menarik daftar terbaru dari URL raw GitHub tersebut saat dibuka,
   TANPA install ulang APK.

## Build Otomatis (GitHub Actions)

Setiap push ke branch `main`:

1. Workflow `.github/workflows/build.yml` berjalan (`Build APK`).
2. Langkahnya: setup Java 17 → setup Flutter stable → `flutter pub get` →
   `flutter analyze` → `flutter build apk --release --split-per-abi`.
3. APK per-ABI diupload sebagai artifact `suryatunnel-apk` dan dirilis di
   tab **Releases** (`SuryaTunnel vX.Y.Z (build N)`).

Build juga bisa dipicu manual dari tab **Actions** → **Run workflow**
(`workflow_dispatch`).

## Persyaratan

- **Flutter 3.50+ / Dart 3.14** (sudah diuji di Flutter 3.50.4, Dart 3.14.4)
- **Android SDK** + JDK 17/21
- Perangkat/emulator **Android 7.0 (API 24)**
  - VPN berjalan penuh di perangkat fisik. **Di emulator, UI berjalan tapi
    tunnel tidak diuji** — gunakan perangkat fisik untuk uji connect.

## Langkah Menjalankan

```bash
# 1. Unduh dependency
flutter pub get

# 2. Hubungkan perangkat Android, lalu jalankan
flutter run

# 3. Build APK release (per ABI, agar ukuran kecil)
flutter build apk --split-per-abi
# hasil: build/app/outputs/flutter-apk/app-arm64-v8a-release.apk
```

> Catatan build: `android/gradle.properties` sengaja membatasi heap Gradle
> (1,28 GB) dan mematikan R8 agar build lancar di mesin RAM 4 GB. Di mesin
> dengan RAM 8 GB+, naikkan kembali (`-Xmx4G`, `org.gradle.workers.max=4`) untuk
> build lebih cepat, dan aktifkan `isMinifyEnabled` bila ingin APK lebih kecil.

> **Catatan ukuran:** library native `libbox` berukuran ±60 MB per ABI.
> Untuk distribusi, gunakan `flutter build appbundle` atau
> `flutter build apk --split-per-abi`.

## Struktur Project

```
lib/
├── main.dart                     # Inisialisasi SingBox + tema SuryaTunnel + shell drawer
├── services/
│   ├── vpn_controller.dart       # Controller VPN: state, server, ping all, import config
│   └── format.dart               # Format byte/durasi/latency
├── screens/
│   ├── home_screen.dart          # Beranda: status, tombol power, timer, statistik
│   ├── config_screen.dart        # Daftar config + import clipboard/paste + ping semua
│   ├── logs_screen.dart          # Viewer log engine
│   ├── settings_screen.dart      # Toggle setelan + izin + info optimasi
│   └── about_screen.dart         # Identitas aplikasi + info engine + cara pakai
└── widgets/
    └── glass_card.dart           # Kartu kaca transparan
assets/
└── default_servers.txt           # Config server bawaan — DIISI ADMIN (auto-import)
test/
└── widget_test.dart              # Unit test helper format
android/app/src/main/
├── AndroidManifest.xml           # Label "SuryaTunnel"
└── res/drawable/ic_vpn.xml       # Ikon notifikasi VPN (monochrome)
```

## Alur Kerja Aplikasi

1. `main()` memanggil `SingBox.instance.initialize()` sebelum `runApp()`.
2. Saat aplikasi dibuka, `VpnController.init()` memastikan daftar server
   terisi otomatis dari `assets/default_servers.txt`, lalu menarik
   pembaruan daftar dari `remoteServersUrl`.
3. Di halaman **Config** pengguna bisa memilih server, import config
   sendiri, dan mengukur ping semua server.
4. Tekan tombol power / Connect → `connectToActiveServer()` → plugin
   menampilkan dialog izin VPN (hanya pertama kali), membangun config
   sing-box lengkap (TUN, DNS, routing), dan menjalankan tunnel.
5. Beranda menampilkan status, durasi sesi, dan statistik live dari
   `watchConnectionState()` / `watchConnectionStats()`.

## Cara Uji dengan Server Sendiri

Aplikasi butuh minimal satu server yang hidup. Lihat
[docs/server-setup.md](docs/server-setup.md) untuk panduan memasang server
**VLESS + Reality** di VPS (Ubuntu/Debian) lengkap dengan perintah `xray x25519`,
`config.json` siap pakai, dan contoh share link `vless://` untuk di-import.

Contoh bentuk link yang diterima import:

```
vless://<UUID>@<IP-SERVER>:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=<PUBLIC_KEY>&sid=<SHORT_ID>&type=tcp#ServerSaya
```

## Kustomisasi Cepat

| Yang ingin diubah | File |
|---|---|
| Nama aplikasi | `android/app/src/main/AndroidManifest.xml` (`android:label`) + `lib/main.dart` (`kAppName`) |
| Warna tema | `lib/main.dart` (`_suryaTheme`) |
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
