# V2RayRiswanTSM

Klien V2Ray/Xray untuk Android oleh **RiswanTSM** — berbasis [v2rayNG](https://github.com/2dust/v2rayNG) (Xray core + v2fly core) dengan branding, nama aplikasi, dan pipeline build sendiri.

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
- Tun mode (hev-socks5-tunnel) + Root mode
- Import via klipboard / QR / file / langganan (subscription)
- Uji kecepatan & ping server, routing kustom, dan Pengaturan lengkap

## Struktur Proyek

```
├── V2rayNG/            # Proyek Gradle aplikasi (Kotlin + Jetpack Compose)
│   └── app/
├── AndroidLibXrayLite/ # Submodule — binding Xray core (libv2ray.aar diunduh dari rilisnya)
├── hev-socks5-tunnel/  # Submodule — tun mode (dikompilasi via compile-hevtun.sh)
└── compile-hevtun.sh   # Skrip ndk-build libhevtun untuk 4 ABI
```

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
