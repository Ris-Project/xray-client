# V2RayRiswanTSM

Klien V2Ray/Xray + SSH tunnel untuk Android oleh **RiswanTSM** — berbasis [v2rayNG](https://github.com/2dust/v2rayNG) (Xray core + v2fly core) dengan branding, nama aplikasi, dan pipeline build sendiri.

[![Build APK](https://github.com/Ris-Project/xray-client/actions/workflows/build.yml/badge.svg)](https://github.com/Ris-Project/xray-client/actions/workflows/build.yml)
[![API](https://img.shields.io/badge/API-24%2B-yellow.svg?style=flat)](https://developer.android.com/about/versions/lollipop)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-blue.svg)](https://kotlinlang.org)

## Unduh APK

Ambil APK terbaru dari halaman [Releases](https://github.com/Ris-Project/xray-client/releases). Setiap push ke `main` otomatis dibangun oleh GitHub Actions dan diunggah sebagai release `V2RayRiswanTSM v<versi> (build N)`.

| Berkas | Keterangan |
|---|---|
| `V2RayRiswanTSM_<versi>_arm64-v8a.apk` | HP/sistem modern 64-bit (paling umum) |
| `V2RayRiswanTSM_<versi>_armeabi-v7a.apk` | HP lama 32-bit |
| `V2RayRiswanTSM_<versi>_x86_64.apk` | Emulator / x86 64-bit |
| `V2RayRiswanTSM_<versi>_x86.apk` | Emulator / x86 32-bit |
| `V2RayRiswanTSM_<versi>_universal.apk` | Semua arsitektur (paling besar) |
| `*_fdroid_*.apk` | Varian dengan appId `com.v2ray.ang.fdroid` (bisa dipasang berdampingan) |

> Catatan: APK CI ditandatangani dengan keystore yang dibuat otomatis per-build, jadi **uninstall dulu** versi lama sebelum memasang versi baru bila gagal instal.

## Fitur

- Protokol: VLESS (XTLS/Reality), VMess, Trojan, Shadowsocks, Socks, HTTP, WireGuard
- **SSH tunnel** (login username + password, via JSch) — profil SSH juga otomatis dari admin
- Tun mode (hev-socks5-tunnel) + Root mode
- Uji kecepatan & ping server, routing kustom, dan Pengaturan lengkap

## Struktur Proyek

```
├── V2rayNG/              # Proyek Gradle aplikasi (Kotlin + Jetpack Compose)
│   └── app/
├── AndroidLibXrayLite/   # Submodule — binding Xray core (libv2ray.aar diunduh dari rilisnya)
├── hev-socks5-tunnel/    # Submodule — tun mode (dikompilasi via compile-hevtun.sh)
├── configs/
│   ├── gratisv2ray.txt   # Config Gratis V2Ray — dikelola admin RiswanTSM
│   ├── gratisssh.txt     # Config Gratis SSH (akun SSH) — dikelola admin RiswanTSM
│   └── config.txt        # Alias lama Config Gratis (kompatibilitas versi lama)
└── compile-hevtun.sh     # Skrip ndk-build libhevtun untuk 4 ABI
```

> Catatan: `gratis.txt` lama sudah diganti nama menjadi `gratisv2ray.txt` supaya tidak bingung dengan akun SSH di `gratisssh.txt`. APK versi lama yang masih fetch `gratis.txt` perlu diupdate ke versi baru (dialog Update Aplikasi muncul otomatis).

## Config Otomatis (Admin) — Config Gratis V2Ray

Aplikasi memuat config **otomatis** ke tab **Config Gratis V2Ray (Admin RiswanTSM)** — pengguna tidak perlu import manual dan tidak bisa edit/share/hapus config:

| Metode | Tab di aplikasi | File yang diedit admin |
| --- | --- | --- |
| Gratis V2Ray | **Config Gratis V2Ray** | [`configs/gratisv2ray.txt`](configs/gratisv2ray.txt) |

1. Isi file: satu link per baris (vless://, vmess://, trojan://, ss://, dll).
2. **Menambah / mengganti config**: admin cukup edit [`configs/gratisv2ray.txt`](configs/gratisv2ray.txt) (commit ke `main`). Aplikasi fetch otomatis saat aplikasi dibuka (throttle 10 menit) dan tiap 15 menit di background.
3. **Config lama otomatis terhapus** saat tidak ada lagi di file — mekanisme replace bawaan subscription.
4. **Config terkunci**: pengguna tidak bisa edit config, tidak bisa share/QR/export, **tombol hapus disembunyikan**, dan tidak ada import manual (klipboard/QR/file/link `v2rayng://` juga diblokir) — semua config hanya datang dari admin.
5. **Alamat server disembunyikan** di daftar config (mis. `s.blibli.***` tidak pernah tampil).
6. Metode lama **"Config Premium"** dihapus total (file `premium.txt` sudah dihapus dari repo — tidak ada tier premium): subscription-nya dihapus otomatis saat aplikasi lama diupdate.
7. **Tombol Donasi** menampilkan QRIS (RISWAN-CELL, TASIKMALAYA) untuk mendukung biaya server — tersedia di halaman config dan menu Tentang.
8. Tombol **Gabung Channel WA** dan kontak **Developer RiswanTSM** tersedia di banner & Tentang.

## Config Otomatis (Admin) — Config Gratis SSH

Tab **Config Gratis SSH** berisi akun SSH yang juga **hanya bisa ditambahkan oleh admin** (mengedit [`configs/gratisssh.txt`](configs/gratisssh.txt) di repo). Pengguna tinggal pilih akun SSH di tab tersebut lalu tekan tombol konek — tunnel SSH berjalan di dalam aplikasi, tanpa aplikasi tambahan.

### Format akun SSH

Satu akun per baris, format `ssh://`:

```
ssh://USERNAME:PASSWORD@HOST:PORT#Nama Akun
```

Contoh (ganti dengan akun asli):

```
ssh://riswan:pass123@sg1.server-ssh.com:22#SSH SG 1
ssh://riswan:pass123@103.0.113.10:443#SSH IP SG
```

Catatan format:

- Port boleh disertakan atau tidak (default `22`).
- Password dengan karakter khusus sebaiknya di-encode, misal `@` menjadi `%40`.
- Baris yang diawali `#` adalah komentar dan diabaikan aplikasi.
- Isi file `gratisssh.txt` saat ini masih **CONTOH FORMAT** — admin wajib menggantinya dengan akun SSH asli agar pengguna bisa konek.

### Cara kerja & koneksi

1. Admin membuat/menyewa SSH server (OpenSSH/Dropbear) dan membuat akun (user + password), lalu menuliskannya di [`configs/gratisssh.txt`](configs/gratisssh.txt).
2. Aplikasi menarik akun otomatis ke tab **Config Gratis SSH** (fetch saat aplikasi dibuka + tiap 15 menit).
3. Pengguna memilih akun SSH dan menekan konek. Aplikasi login ke server SSH (JSch), lalu mem-broadcast lalu lintas HP ke dalam tunnel melalui `direct-tcpip` (seperti `ssh -D`) — mode VPN, proxy, per-app, dan root tetap berfungsi seperti biasa.
4. **Ping** untuk profil SSH = waktu koneksi TCP ke server SSH. **Kecepatan** tampil di notifikasi seperti biasa.
5. Keterbatasan wajar SSH: UDP tidak bisa dibawa tunnel (DNS otomatis diubah menjadi DNS-over-TCP; QUIC/HTTP3 akan fallback ke TCP).

## Update Aplikasi Otomatis

- Saat ada rilis baru di [Releases](https://github.com/Ris-Project/xray-client/releases), aplikasi menampilkan dialog **"Update Aplikasi Tersedia"** dengan tombol **Update Aplikasi Sekarang** — APK diunduh dan dipasang langsung tanpa uninstall (config tetap aman).
- APK rilis ditandatangani dengan keystore stabil yang disimpan di GitHub Secrets (`APP_KEYSTORE_BASE64`), jadi update-over-install selalu berhasil.

## Build Lokal

Butuh JDK 21, Android SDK (platform 37.1, build-tools 37.0.0) dan NDK 30.0.16248370:

```bash
git clone --recurse-submodules https://github.com/Ris-Project/xray-client.git
cd xray-client
bash compile-hevtun.sh
mkdir -p V2rayNG/app/libs && cp -a libs/. V2rayNG/app/libs/
curl -fL -o V2rayNG/app/libs/libv2ray.aar \
  https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.12.11/libv2ray.aar
cd V2rayNG && echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleRelease -PNDK_VERSION=30.0.16248370
```

## Kredit

- Upstream: [2dust/v2rayNG](https://github.com/2dust/v2rayNG) — [GPL-3.0](LICENSE)
- Core: [XTLS/Xray-core](https://github.com/XTLS/Xray-core), [v2fly/v2ray-core](https://github.com/v2fly/v2ray-core)
- Tun: [heiher/hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel)
- SSH: [mwiede/jsch](https://github.com/mwiede/jsch) (fork JSch, LGPL-2.1)
