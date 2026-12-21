# Panduan Setup Server VLESS + Reality (untuk uji aplikasi)

Aplikasi client membutuhkan server tunneling yang hidup. Panduan ini membuat
server **VLESS + Reality + Vision flow** di VPS Ubuntu/Debian — protokol yang
paling tahan deteksi saat ini karena trafiknya meniru HTTPS normal.

## 1. Persiapan VPS

- VPS Ubuntu 22.04/24.04 atau Debian 12, minimal 512 MB RAM.
- Buka port 443/TCP di firewall penyedia VPS.

```bash
sudo apt update && sudo apt install -y curl
```

## 2. Install Xray-core

```bash
bash -c "$(curl -L https://github.com/XTLS/Xray-install/raw/main/install-release.sh)" @ install
```

Binary terpasang di `/usr/local/bin/xray`, config di `/usr/local/etc/xray/config.json`.

## 3. Generate Kredensial

```bash
# UUID untuk user
xray uuid
# contoh hasil: 0b3cd4e6-7f8a-9c0d-1e2f-3a4b5c6d7e8f

# Key pair Reality: privateKey untuk server, publicKey untuk client
xray x25519
# contoh hasil:
#   Private key: KF7xS8vX2Zw9...   <- dipakai di config SERVER
#   Public key:  pQ3rT5yU1oP0...    <- dipakai di link CLIENT (pbk)

# Short ID acak (8-16 karakter hex)
openssl rand -hex 8
# contoh hasil: a1b2c3d4e5f6a7b8
```

Catat ketiga nilai ini. SNI target (`www.microsoft.com`) harus domain besar
yang mendukung TLS 1.3 dan tidak diblokir dari lokasi VPS:

```bash
# tes apakah target dapat diakses dari VPS (harus status 200 / TLS sukses)
curl -sI https://www.microsoft.com --tlsv1.3 | head -1
```

## 4. Config Server

Timpa `/usr/local/etc/xray/config.json`:

```json
{
  "log": { "loglevel": "warning" },
  "inbounds": [
    {
      "listen": "0.0.0.0",
      "port": 443,
      "protocol": "vless",
      "settings": {
        "clients": [
          {
            "id": "GANTI-DENGAN-UUID",
            "flow": "xtls-rprx-vision"
          }
        ],
        "decryption": "none"
      },
      "streamSettings": {
        "network": "tcp",
        "security": "reality",
        "realitySettings": {
          "dest": "www.microsoft.com:443",
          "serverNames": ["www.microsoft.com"],
          "privateKey": "GANTI-DENGAN-PRIVATE-KEY",
          "shortIds": ["GANTI-DENGAN-SHORT-ID"]
        }
      }
    }
  ],
  "outbounds": [{ "protocol": "freedom" }]
}
```

Jalankan dan aktifkan saat boot:

```bash
sudo systemctl restart xray
sudo systemctl enable xray
sudo systemctl status xray --no-pager
```

Jika gagal jalan, cek kesalahan config:

```bash
xray run -test -c /usr/local/etc/xray/config.json
journalctl -u xray -n 20 --no-pager
```

## 5. Susun Share Link untuk Aplikasi

Bentuk link (tempel di dialog **Import** aplikasi):

```
vless://<UUID>@<IP-VPS>:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=<PUBLIC-KEY>&sid=<SHORT-ID>&type=tcp#ServerSaya
```

Contoh lengkap (nilai ilustrasi):

```
vless://0b3cd4e6-7f8a-9c0d-1e2f-3a4b5c6d7e8f@203.0.113.10:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=pQ3rT5yU1oP0aB2cD3eF4gH5iJ6kL7mN8oP9qR0sT1U&sid=a1b2c3d4e5f6a7b8&type=tcp#VPS-Jakarta
```

## 6. Uji End-to-End

1. Pastikan di VPS: `sudo ss -tlnp | grep 443` menampilkan xray listening.
2. Di aplikasi: tab **Server** → **Import** → tempel link → tekan Import.
3. Ketuk tile server yang muncul → dialog izin VPN → **OK**.
4. Kembali ke **Beranda** → status "Tersambung", tekan **Ping** untuk cek latency.
5. Buka situs apa saja di browser perangkat — trafik melewati tunnel.

## Troubleshooting

| Gejala | Kemungkinan penyebab |
|---|---|
| Connect gagal "connection refused" | Port 443 diblokir firewall / xray tidak berjalan |
| Tersambung tapi tidak ada trafik | `pbk`/`sid`/`sni` di link tidak cocok dengan config server |
| Ping gagal, tersambung | SNI target tidak dapat diakses dari VPS — ganti `dest`/`serverNames` |
| Log: "REALITY: processed invalid connection" | Client salah parameter Reality (normal untuk scanner, abaikan jika client sendiri jalan) |
| Waktu server & client beda jauh | Reality sensitif jeda waktu; sinkronkan NTP di VPS (`timedatectl`) |

## Alternatif Tanpa Edit Manual

Panel **3x-ui** (open source) menyediakan web UI untuk membuat inbound
VLESS/Reality, multi-user, dan langsung menampilkan share link/QR:

```bash
bash <(curl -Ls https://raw.githubusercontent.com/mhsanaei/3x-ui/master/install.sh)
```

> Keamanan: setelah panel terpasang, batasi akses port panel (ubah port
> default, gunakan path acak) dan selalu pakai UUID yang kuat.
