# BaseTunnel

Klien V2Ray/Xray + SSH tunnel untuk Android oleh **RiswanTSM** — berbasis [v2rayNG](https://github.com/2dust/v2rayNG) (Xray core + v2fly core) dengan branding, nama aplikasi, dan pipeline build sendiri.

**Connect • Secure • Fast** — *Pilih Config Favoritmu: SSH atau V2Ray!*

[![Build APK](https://github.com/Ris-Project/xray-client/actions/workflows/build.yml/badge.svg)](https://github.com/Ris-Project/xray-client/actions/workflows/build.yml)
[![API](https://img.shields.io/badge/API-24%2B-yellow.svg?style=flat)](https://developer.android.com/about/versions/lollipop)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-blue.svg)](https://kotlinlang.org)

## Unduh APK

Ambil APK terbaru dari halaman [Releases](https://github.com/Ris-Project/xray-client/releases). Setiap push ke `main` otomatis dibangun oleh GitHub Actions dan diunggah sebagai release `BaseTunnel v<versi> (build N)`.

| Berkas | Keterangan |
|---|---|
| `BaseTunnel_<versi>_arm64-v8a.apk` | HP/sistem modern 64-bit (paling umum) |
| `BaseTunnel_<versi>_armeabi-v7a.apk` | HP lama 32-bit |
| `BaseTunnel_<versi>_x86_64.apk` | Emulator / x86 64-bit |
| `BaseTunnel_<versi>_x86.apk` | Emulator / x86 32-bit |
| `BaseTunnel_<versi>_universal.apk` | Semua arsitektur (paling besar) |
| `*_fdroid_*.apk` | Varian dengan appId `com.v2ray.ang.fdroid` (bisa dipasang berdampingan) |

> Catatan: APK rilis ditandatangani dengan keystore stabil yang disimpan di GitHub Secrets (`APP_KEYSTORE_BASE64`), jadi update-over-install selalu berhasil.

## Fitur

- Protokol: VLESS (XTLS/Reality), VMess, Trojan, Shadowsocks, Socks, HTTP, WireGuard
- **SSH tunnel** mode payload/proxy (bug): payload HTTP + proxy acak dari file admin, via JSch
- Tun mode (hev-socks5-tunnel) + Root mode
- Tampilan sesuai poster: tab SSH / V2Ray, badge protokol (`vless · ws · tls`, `ssh`), status **Aktif**, tombol **Connect** biru
- Navigasi bawah: **Home, Stats** (kecepatan + total sesi live), **Riwayat** (riwayat koneksi), **Pengaturan**
- Uji kecepatan & ping server, routing kustom, dan Pengaturan lengkap

## Struktur Proyek

```
├── V2rayNG/              # Proyek Gradle aplikasi (Kotlin + Jetpack Compose)
│   └── app/
├── AndroidLibXrayLite/   # Submodule — binding Xray core (libv2ray.aar diunduh dari rilisnya)
├── hev-socks5-tunnel/    # Submodule — tun mode (dikompilasi via compile-hevtun.sh)
├── configs/
│   ├── gratisv2ray.txt   # Tab "V2Ray" — dikelola admin RiswanTSM
│   ├── gratisssh.txt     # Tab "SSH" — akun SSH, dikelola admin RiswanTSM
│   ├── gratisproxy.txt   # Proxy/bug untuk mode payload SSH — dikelola admin
│   ├── gratispayload.txt # Payload untuk mode payload SSH — dikelola admin
│   └── config.txt        # Alias lama Config Gratis (kompatibilitas versi lama)
└── compile-hevtun.sh     # Skrip ndk-build libhevtun untuk 4 ABI
```

> Catatan: `gratis.txt` lama sudah diganti nama menjadi `gratisv2ray.txt` supaya tidak bingung dengan akun SSH di `gratisssh.txt`. APK versi lama yang masih fetch `gratis.txt` perlu diupdate ke versi baru (dialog Update Aplikasi muncul otomatis).

## Config Otomatis (Admin) — Tab V2Ray

Aplikasi memuat config **otomatis** ke tab **V2Ray (Admin RiswanTSM)** — pengguna tidak perlu import manual dan tidak bisa edit/share/hapus config:

| Metode | Tab di aplikasi | File yang diedit admin |
| --- | --- | --- |
| Gratis V2Ray | **V2Ray** | [`configs/gratisv2ray.txt`](configs/gratisv2ray.txt) |

1. Isi file: satu link per baris (vless://, vmess://, trojan://, ss://, dll).
2. **Menambah / mengganti config**: admin cukup edit [`configs/gratisv2ray.txt`](configs/gratisv2ray.txt) (commit ke `main`). Aplikasi fetch otomatis saat aplikasi dibuka (throttle 10 menit) dan tiap 15 menit di background.
3. **Config lama otomatis terhapus** saat tidak ada lagi di file — mekanisme replace bawaan subscription.
4. **Config terkunci**: pengguna tidak bisa edit config, tidak bisa share/QR/export, **tombol hapus disembunyikan**, dan tidak ada import manual — semua config hanya datang dari admin.
5. **Alamat server disembunyikan** di daftar config; yang tampil hanya nama, badge protokol (`vless · ws · tls`), dan status **Aktif / Timeout**.
6. **Tombol Donasi** menampilkan QRIS (RISWAN-CELL, TASIKMALAYA) untuk mendukung biaya server.
7. Tombol **Gabung Channel WA** dan kontak **Developer RiswanTSM** tersedia di banner & Tentang.

## Config Otomatis (Admin) — Tab SSH (Mode Payload/Proxy)

Tab **SSH** berisi akun SSH yang **hanya bisa ditambahkan oleh admin**. Koneksi SSH memakai tiga file admin sekaligus:

| Peran | File | Isi |
| --- | --- | --- |
| Akun SSH | [`configs/gratisssh.txt`](configs/gratisssh.txt) | `HOST:PORT@USER:PASSWORD` (payload/proxy global) atau `HOST:PORT@USER:PASSWORD#Nama \| payload \| proxy` (khusus per config) |
| Proxy / bug global | [`configs/gratisproxy.txt`](configs/gratisproxy.txt) | `IP:PORT` atau `DOMAIN:PORT` (satu per baris, dipilih acak saat konek) |
| Payload global | [`configs/gratispayload.txt`](configs/gratispayload.txt) | Baris payload pertama yang bukan komentar |

### Format akun SSH

**1. Pakai payload + proxy global** (gratispayload.txt + gratisproxy.txt):

```
sgg1.seni-sanggar.my.id:80@cutee:123
sgg1.seni-sanggar.my.id:443@cutee:123
```

**2. Payload + proxy khusus per config** (dipisah tanda `|`): tiap config punya payload dan proxy sendiri, tidak ikut payload/proxy global:

```
sgg1.seni-sanggar.my.id:80@cutee:123#XL Edukasi Jabar | HEAD / HTTP/1.1[crlf]Host: edu.ruangguru.com[crlf][crlf]PATCH / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf][crlf][split]HTTP/ 1[crlf][crlf] | 104.18.106.64:80
sgg1.seni-sanggar.my.id:80@cutee:123#XL Edukasi Jatim | HEAD / HTTP/1.1[crlf]Host: io.ruangguru.com[crlf][crlf]PATCH / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf][crlf][split]HTTP/ 1[crlf][crlf] | 104.17.3.81:80
```

- Tanpa port juga bisa (default `22`): `host@user:pass`
- Nama boleh ditambah setelah `#`: `host:port@user:pass#SSH - SG 01`
- Bagian payload boleh dikosongkan (pakai payload global) tapi proxy tetap diisi: `akun#Nama | | proxy`
- Format lama `ssh://user:pass@host:port#Nama` masih didukung.

### Format payload

Contoh (baris pertama yang dipakai):

```
GET wss://BUG.COM/ HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf][crlf]
```

Placeholder yang diganti otomatis oleh aplikasi: `[host]` `[port]` `[user]` `[pass]` `[proxy]` `[proxyport]` `[ua]` `[crlf]` `[cr]` `[lf]`. Pakai `[host]` supaya satu payload cocok untuk semua akun.

### Cara konek

1. Aplikasi menarik akun + proxy + payload otomatis saat dibuka (cache disimpan, jadi tetap bisa konek walau GitHub sulit dijangkau saat online).
2. Pengguna pilih akun di tab **SSH** lalu tekan **Connect**.
3. Aplikasi konek ke proxy/bug (kalau ada), kirim payload, menunggu respons HTTP (mis. `101 Switching Protocols`), lalu SSH handshake berjalan di atas koneksi itu — persis seperti aplikasi SSH tunnel biasanya. Tanpa proxy/payload, konek langsung ke server SSH.
4. Modus VPN, proxy, per-app, root, dan tethering tetap berfungsi seperti biasa.
5. Ping profil SSH = waktu koneksi TCP ke server SSH (atau ke proxy saat mode payload). Batasan wajar: UDP tidak bisa dibawa tunnel — DNS otomatis diubah menjadi DNS-over-TCP, QUIC/HTTP3 fallback ke TCP.

## Config SSH Sendiri di Aplikasi (Tambah Config SSH)

Selain config otomatis dari admin, sekarang ada editor **Tambah Config SSH** (menu titik tiga di kanan atas). Ini mengikuti alur HTTP Custom: kamu isi sendiri akun + payload + bug, seperti contoh repo [HTTP-CUSTOM-HEADERS-VPN](https://github.com/abdoxfox/HTTP-CUSTOM-HEADERS-VPN) yang mengisinya lewat `settings.ini`:

| Kolom | Isi | Perilaku kosong |
| --- | --- | --- |
| Username / Password SSH | akun SSH asli (server harus mengenalinya) | username wajib, tanpa ini save ditolak |
| Payload | payload ala HTTP Custom dengan placeholder `[crlf] [cr] [lf] [ua] [split] [host] [port] [user] [pass] [proxy] [proxyport] [ssl]` | kosong = SSH langsung (mode 0) |
| Bug / Proxy | `host:port` edge tempat payload dikirim | kosong = langsung ke host SSH |

- Config buatan sendiri **selalu masuk grup "Config Saya"** dan **tidak pernah dihapus oleh Update Config** (versi lama menyimpannya di grup langganan admin sehingga ter-replace saat update - itu sebabnya "config hilang/tidak nambah").
- Port `443` otomatis TLS dulu (SNI dari host payload), sama dengan mode SSL/TLS HTTP Custom; marker `[ssl]` memaksa TLS di port lain.
- Kalau bug tidak bisa membuka tunnel, aplikasi otomatis mencoba bug global lalu langsung ke host SSH.
- Catatan penting: **akun harus akun SSH asli yang valid di server**. Popup "Akun SSH ditolak server" berarti tunnel berfungsi tetapi user/password ditolak server — ganti akun di editor ini atau di `configs/gratisssh.txt` (tanpa build ulang APK).


## Perbaikan v2.7.25 (Install APK Gagal "Paket Tampaknya Tidak Valid" — Download Korup)

1. **Akar masalah**: APK di GitHub 100% valid (CRC utuh, sertifikat stabil sama untuk semua build — diverifikasi dari isi APK), tetapi download lewat jaringan XL sering **berhenti di tengah jalan**. Browser/DownloadManager Android **mengalokasikan ukuran file penuh sejak awal**, jadi file yang kelihatan "35 MB utuh" di File Manager bisa berisi data yang belum selesai — Android menolaknya dengan pesan *"Aplikasi tidak diinstal karena paket tampaknya tidak valid"*. Adanya file `.pending-xxxx-BaseTunnel_...apk` di folder Download adalah tanda download masih berjalan/belum selesai.
2. **Update Aplikasi dalam aplikasi kini memverifikasi ukuran unduhan** terhadap `Content-Length` server: file yang terpotong otomatis dibuang dan diulang (maks. 3 percobaan, jeda 3 detik), jadi tidak pernah lagi menyerahkan APK setengah jadi ke installer.
3. **File download yang gagal dibuang otomatis** (termasuk file config/langganan yang terpotong) supaya tidak ada file korup yang tersimpan.
4. File `.pending-...apk` di folder Download boleh dihapus dengan aman; install APK harus menunggu download benar-benar selesai (ukuran persis sesuai daftar release).

## Update Config ILFIX JB 24 Des 2026 (Core Xray 26.2.6 Menghapus allowInsecure — Migrasi ke Pin Sertifikat `pcs`)

1. **Perbaikan v2.7.24 kemarin (`insecure=1`) kini ditolak aplikasi sendiri**: BaseTunnel memakai core Xray 26.2.6+ yang **sudah menghapus fitur `allowInsecure`** demi keamanan. Saat profil ILFIX JB lama dipakai konek, muncul dialog *"allowInsecure 功能已被移除，迁移为 pinnedPeerCertSha256 (pcs) 和 verifyPeerCertByName (vcn)"* dan toast *"当前节点使用未加密连接"* — app menolak profil yang `insecure=1` tanpa pin sertifikat (`LauncherManager` memeriksa `insecure == true && pinnedCA256 kosong`), lalu core menolak config ber-`allowInsecure` saat parse. Jadi config kemarin **tidak bisa jalan di APK terbaru**, walaupun logikanya benar waktu itu.
2. **Solusi resmi sesuai migrasi app: pin sertifikat (`pcs`)**. Field `pcs` di link vmess dipetakan ke `pinnedCA256` → Xray `pinnedPeerCertSha256`. Isinya **sidik jari SHA-256 sertifikat server format hex**: `69b96a88069ccf1440027b9b3c2b78d1a002114c4e6f17237c19c0d6905a7763` (sertifikat Let's Encrypt `CN=free.wstore.biz.id`, berlaku 3 Des 2026 – 3 Mar 2027). Dengan pin yang cocok, TLS **tetap sepenuhnya terenkripsi dan terverifikasi** — bukan sekadar mematikan verifikasi seperti `allowInsecure` — sehingga SNI bug `vplay.iflix.com` boleh beda dari sertifikat.
3. **Diverifikasi langsung di Xray-core 26.2.6 asli** (versi yang sama dengan app): pin hex benar + SNI bug = **HTTP 204 ±0,7 detik**; pin salah = ditolak (`peer cert hash mismatch`); tanpa pin = ditolak (`x509: certificate is valid for free.wstore.biz.id, not vplay.iflix.com`); pin format base64 = ditolak (core 26.2.6 meminta **hex**, berbeda dari kunci lama `pinnedPeerCertificateChainSha256` era 25.x).
4. **Config [`configs/gratisv2ray.txt`](configs/gratisv2ray.txt) diganti**: "ILFIX JB" kini SNI bug + `pcs` (tanpa `insecure`), "ILFIX JB 2 (Cadangan)" tetap SNI asli `free.wstore.biz.id`. Kedua jalur lolos uji 204. Fix sampai ke HP lewat **Update Config** — tanpa update APK. 
5. **Kalau suatu saat konek gagal lagi dengan error sertifikat** (kemungkinan setelah cert diperbarui, paling lambat 3 Mar 2027): buka editor profil ILFIX JB → field **"Certificate fingerprint (SHA-256)"** → tombol **"Fetch certificate fingerprint"** (app mengambil pin terbaru langsung dari server), atau tunggu admin memperbarui config.

## Perbaikan v2.7.24 (ILFIX JB Tidak Bisa Konek — Sertifikat SSL Server Berubah)

> **Catatan (24 Des 2026):** pendekatan `insecure=1` di bagian ini **sudah digantikan** — core Xray 26.2.6+ menghapus `allowInsecure`. Solusi terkini memakai pin sertifikat `pcs`, lihat bagian "Update Config ILFIX JB 24 Des 2026" di atas.

1. **Akar masalah ditemukan lewat tes Xray-core asli**: server ILFIX JB (`free.wstore.biz.id`) kini memakai sertifikat SSL yang **hanya valid untuk `free.wstore.biz.id`**, sedangkan config lama memaksa SNI bug `vplay.iflix.com`. Verifikasi TLS aktif (`insecure=0`) membuat handshake gagal di setiap percobaan konek — log Xray: `x509: certificate is valid for free.wstore.biz.id, not vplay.iflix.com`. Akibatnya V2Ray ILFIX JB tidak pernah bisa terhubung, di XL maupun jaringan lain (server sendiri hidup: TLS + WebSocket `/vmess` menjawab `101 Switching Protocols`).
2. **Config ILFIX JB diperbaiki** di [`configs/gratisv2ray.txt`](configs/gratisv2ray.txt): SNI bug `vplay.iflix.com` tetap dipertahankan agar jalur bug XL tetap berfungsi, dengan tambahan `insecure=1` supaya ketidakcocokan sertifikat tidak lagi memblokir koneksi. Diuji end-to-end lewat Xray-core: TLS (SNI bug) → WebSocket `/vmess` → auth VMess → tes `https://www.gstatic.com/generate_204` = **HTTP 204 ±0,4 detik**, keluar lewat IP server.
3. **Config cadangan "ILFIX JB 2 (Cadangan)"** ditambahkan: SNI/host langsung `free.wstore.biz.id` dengan sertifikat valid (`insecure=0`) sebagai jalur kedua yang aman bila jalur bug macet.
4. Perbaikan sampai ke HP pengguna **otomatis lewat Update Config** (engine langganan mengganti profil lama) — tidak perlu update APK untuk config-nya. Bump versi APK hanya sebagai rilis rutin v2.7.24 (build 797).

## Perbaikan v2.7.15 (SSH Benar-Benar Internetan - Bug SOCKS Ditemukan)

1. **Bug fatal di jembatan SOCKS SSH diperbaiki**: server SOCKS5 lokal (jembatan antara VPN dan tunnel SSH) membaca header request SOCKS5 hanya 3 byte, lalu mengakses byte ke-4 (ATYP) sehingga **crash di SETIAP koneksi** dan menutup socket tanpa jawaban. Akibatnya: banner muncul, login OK, tapi "Tes koneksi gagal: Connection reset" dan sesi dial ulang terus ("sesi terputus") - tidak ada data yang pernah lewat.
2. Header request SOCKS5 sekarang dibaca 4 byte (VER, CMD, RSV, ATYP) seperti seharusnya. Diuji end-to-end lewat jalur identik app: payload bug CF -> 101 -> login SSH -> channel direct-tcpip -> HTTPS gstatic/google = **HTTP 204 berulang kali** (584 ms / 250 ms / 242 ms).
3. Setelah tes koneksi sukses, tidak ada lagi loop "SSH: sesi terputus, menghubungkan ulang" - internet benar-benar jalan lewat mode SSH.

## Perbaikan v2.7.14 (Banner SSH + Tanpa Config Manual)

1. **Banner SSH muncul begitu konek**: segera setelah login SSH sukses, log menampilkan **"Banner SSH: SSH-2.0-..."** dari server - bukti nyata koneksi terbuka, sama seperti debug mode HTTP Custom ("kalo konek langsung muncul banner SSH").
2. **Tab "Config Saya" dihapus**: grup config buatan user beserta seluruh isinya dihapus otomatis saat aplikasi start. Config hanya datang dari langganan admin (Config Gratis V2Ray / Config Gratis SSH).
3. **Tidak ada lagi Tambah Config manual**: menu import manual (SSH/VMess/QR/clipboard/file) dihilangkan dari aplikasi. Semua config dikelola otomatis oleh langganan admin.

## Perbaikan v2.7.13 (Log "Terhubung" + Hapus Config Sendiri)

1. **Log kini bilang "Koneksi terhubung (nama config)"** begitu tes koneksi pertama sukses - sebelumnya hanya muncul "Tes koneksi: X ms", dan baris "Koneksi diputus" dari sesi sebelumnya membuat koneksi sukses kelihatan seperti gagal.
2. **Tes koneksi otomatis saat konek**: 2,5 detik setelah VPN berhasil start, aplikasi otomatis menjalankan tes koneksi - angka **ms** langsung muncul di Log dan di bilah koneksi tanpa harus menekan apa pun, baik mode V2Ray maupun SSH.
3. **Config buatan sendiri bisa dihapus**: config di grup **"Config Saya"** (hasil Tambah Config SSH / import) kini punya menu **Edit** dan **Hapus** (titik tiga di kartu config). Config langganan admin tetap terkunci (dikelola otomatis, tidak boleh dihapus manual).

## Perbaikan "Masih Gak Bisa Internetan" (v2.7.12)

Diagnosis live di server SSH gratis (dropbear di balik bug websocket) menemukan akar masalah datanya: **DNS di sisi server flaky** - nama yang sama bisa gagal 12/12 ("Connect failed") lalu normal lagi, jadi login SSH sukses tetapi semua koneksi data (tes koneksi gstatic, browsing) mati. Perbaikan di aplikasi:

1. **Fallback DNS di jembatan SOCKS**: kalau server gagal membuka channel ke sebuah hostname, aplikasi mencoba resolusi di perangkat (carrier) lalu DNS-over-SSH ke 1.1.1.1 (target IP, selalu bisa dibuka) dan meneruskan ke IP hasil resolusi - sama seperti trik dns2socks milik HTTP Custom. Hasilnya di-cache 60 detik.
2. **Redial otomatis**: kalau login OK tetapi tes koneksi gagal dua URL, sesi SSH diputus dan dial ulang (bug/edge berikutnya dirotasi), maksimal 1x per menit.
3. **Update Config lewat tunnel**: saat profil SSH aktif, update langganan diambil **lewat port SOCKS tunnel** dulu (proses aplikasi di luar VPN, internet carrier mentahnya sering diblok), sehingga "Update Config" benar-benar mendapat config terbaru admin.
4. **Auto-heal config basi**: begitu tes koneksi SSH pertama sukses, aplikasi otomatis menarik config admin terbaru - HP yang macet di akun lama sembuh sendiri.
5. Config "XL Edukasi Konek (Bug CF)" (:443, payload ganda via bug Cloudflare) kembali tersedia sebagai jalur kedua yang teruji buka tunnel + bawa data.

## Update Aplikasi Otomatis

- Saat ada rilis baru di [Releases](https://github.com/Ris-Project/xray-client/releases), aplikasi menampilkan dialog **"Update Aplikasi Tersedia"** dengan tombol **Update Aplikasi Sekarang** — APK diunduh dan dipasang langsung tanpa uninstall (config tetap aman).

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
