import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart' show rootBundle;
import 'package:sing_box/sing_box.dart';

/// Controller tunggal yang membungkus plugin `sing_box` untuk seluruh
/// aplikasi.
///
/// Tanggung jawab:
/// - mengikuti stream status & statistik VPN secara live;
/// - memuat / menyimpan daftar server (profil tersimpan native oleh plugin);
/// - connect / disconnect / ping / import server;
/// - memuat dan menyimpan pengaturan.
class VpnController extends ChangeNotifier {
  VpnController();

  /// Lokasi aset berisi config server bawaan yang disiapkan admin.
  ///
  /// Isi file ini dengan share link (vless://, vmess://, trojan://, ss://,
  /// hysteria2://, dst.) satu per baris. Baris yang diawali `#`, `//`, atau
  /// `;` dianggap komentar dan diabaikan. Aplikasi otomatis mengimpor isi
  /// file ini saat daftar server masih kosong — pengguna TIDAK perlu
  /// melakukan import manual.
  static const String defaultServersAsset = 'assets/default_servers.txt';

  /// URL sumber daftar server milik admin (file di repo GitHub).
  ///
  /// Saat admin menambah/mengubah link server di file
  /// `assets/default_servers.txt` pada repo, aplikasi yang SUDAH terpasang
  /// menarik daftar terbaru dari URL ini — TANPA install ulang APK dan
  /// TANPA download ulang. Dijalankan otomatis setiap aplikasi dibuka,
  /// dan manual lewat tombol "Update server" di tab Server.
  static const String remoteServersUrl =
      'https://raw.githubusercontent.com/Ris-Project/xray-client/main/'
      'assets/default_servers.txt';

  SingBox get _box => SingBox.instance;

  /// Status tunnel saat ini (disconnected / connecting / connected / ...).
  SingBoxConnectionState state = SingBoxConnectionState.initial;

  /// Statistik trafik live (kecepatan, total, jumlah koneksi).
  SingBoxConnectionStats stats = SingBoxConnectionStats.empty;

  /// Daftar profil server yang tersimpan di plugin.
  List<SingBoxServerConfig> servers = [];

  /// Profil server yang sedang aktif (akan dipakai saat connect).
  SingBoxServerConfig? activeServer;

  /// Pengaturan persisten plugin (auto connect, kill switch, dst).
  SingBoxSettings settings = const SingBoxSettings();

  /// true saat ada operasi connect/disconnect yang sedang berjalan.
  bool busy = false;

  /// true saat sedang menarik update daftar server dari admin.
  bool updatingServers = false;

  /// Hasil ping terakhir terhadap server aktif (null = belum diuji).
  SingBoxPingResult? lastPing;

  /// Hasil "Ping semua" per server id (dipakai halaman Config).
  Map<String, SingBoxPingResult> pingResults = {};

  /// true saat pengukuran ping semua server sedang berjalan.
  bool pingingAll = false;

  StreamSubscription<SingBoxConnectionState>? _stateSub;
  StreamSubscription<SingBoxConnectionStats>? _statsSub;

  /// Mulai mendengarkan stream status & statistik, lalu muat data tersimpan.
  Future<void> init() async {
    _stateSub = _box.watchConnectionState().listen((s) {
      final wasActive = state.status.isActive;
      state = s;
      notifyListeners();
      // Ping otomatis sekali tepat setelah tersambung, supaya kartu server
      // di beranda langsung menampilkan latency (gaya aplikasi premium).
      if (s.status == SingBoxConnectionStatus.connected && !wasActive) {
        unawaited(_autoPing());
      }
    });
    _statsSub = _box.watchConnectionStats().listen((s) {
      stats = s;
      notifyListeners();
    });
    await refreshServers();
    // ==== TUNING KELAJUAN & PING (target ping < 100 ms, no lag video) ====
    // Semua aturan di bawah di-set sekali saat aplikasi dibuka:
    //
    // 1. PAKSA IPv4 — server tunnel (VLESS via CDN) dan banyak jaringan
    //    seluler tidak punya IPv6 yang benar-benar bisa dipakai. Dengan
    //    default `dual`, aplikasi bisa tampak "terhubung" tetapi trafik
    //    menuju alamat IPv6 timeout sehingga terasa tidak bisa internetan.
    //    Mode `ipv4` membuat DNS hanya menjawab IPv4 dan koneksi IPv6
    //    langsung ditolak, jadi aplikasi langsung pakai IPv4.
    //
    // 2. DNS TERCEPAT — pakai resolver publik Cloudflare 1.1.1.1 dan
    //    1.0.0.1 (sama seperti aplikasi referensi). Resolusi nama yang
    //    cepat mempercepat buka halaman & mulai putar video.
    //
    // 3. BLOKIR QUIC (UDP 443 / HTTP-3) — QUIC lewat tunnel VLESS+WS via
    //    CDN sering berasap/lossy sehingga YouTube & TikTok buffering.
    //    Diblokir, aplikasi video otomatis memakai HTTP/2 over TCP yang
    //    jauh lebih stabil melalui tunnel -> streaming halus tanpa lag.
    try {
      await _box.updateRoutingRules(
        (rules) => rules.copyWith(
          ipVersion: SingBoxIpVersion.ipv4,
          dnsServers: const ['1.1.1.1', '1.0.0.1'],
          blockQuic: true,
        ),
      );
    } catch (_) {
      // Best-effort; jika gagal, default plugin tetap dipakai.
    }
    await _ensureDefaultServers();
    // Update daftar server OTOMATIS dari sumber admin setiap aplikasi
    // dibuka — admin cukup mengubah file di repo, pengguna tidak perlu
    // install ulang ataupun download ulang APK.
    try {
      await updateServersFromRemote();
    } catch (_) {
      // Offline / jaringan gagal — daftar tersimpan tetap dipakai.
    }
    try {
      settings = await _box.getSettings();
    } on SingBoxException {
      // Biarkan default jika penyimpanan belum siap.
    }
    notifyListeners();
  }

  /// Pastikan daftar server terisi OTOMATIS tanpa import manual.
  ///
  /// Aturannya:
  /// - Daftar kosong  -> isi dari config bawaan admin di
  ///   [defaultServersAsset] lalu jadikan server pertama aktif.
  /// - Daftar sudah berisi (misalnya hasil import admin di perangkat) ->
  ///   dipakai apa adanya, tidak ada yang ditimpa; jika belum ada yang
  ///   aktif, server pertama dijadikan aktif agar tombol connect langsung
  ///   siap dipakai.
  Future<void> _ensureDefaultServers() async {
    if (servers.isEmpty) {
      try {
        final content = await _loadDefaultServersAsset();
        if (content.isNotEmpty) {
          final imported = await _box.importServerConfigs(content);
          if (imported.isNotEmpty && activeServer == null) {
            await _box.setActiveServerConfig(imported.first.id);
          }
          await refreshServers();
        }
      } catch (_) {
        // Best-effort: aset tidak ditemukan atau gagal dimuat — biarkan
        // daftar tetap kosong, pengguna masih bisa import manual.
      }
    } else if (activeServer == null) {
      await _box.setActiveServerConfig(servers.first.id);
      await refreshServers();
    }
  }

  /// Baca aset config bawaan, buang baris komentar dan baris kosong, lalu
  /// kembalikan isi yang siap diimport. String kosong berarti admin belum
  /// mengisi link server.
  Future<String> _loadDefaultServersAsset() async {
    final raw = await rootBundle.loadString(defaultServersAsset);
    return _filterConfigLines(raw);
  }

  /// Buang baris komentar (`#`, `//`, `;`) dan baris kosong dari teks
  /// config. Baris yang tersisa adalah share link siap import.
  static String _filterConfigLines(String raw) {
    final lines = raw
        .split(RegExp(r'\r\n|\r|\n'))
        .map((line) => line.trim())
        .where(
          (line) =>
              line.isNotEmpty &&
              !line.startsWith('#') &&
              !line.startsWith('//') &&
              !line.startsWith(';'),
        )
        .toList();
    return lines.join('\n');
  }

  /// Update daftar server OTOMATIS dari sumber admin di [remoteServersUrl].
  ///
  /// Hanya MENAMBAH server baru (tidak menghapus profil yang sudah ada di
  /// perangkat). Mengembalikan jumlah server baru yang berhasil ditambahkan
  /// (0 = daftar sudah terbaru). Melempar exception jika jaringan gagal.
  Future<int> updateServersFromRemote() async {
    if (updatingServers) return 0;
    updatingServers = true;
    notifyListeners();
    try {
      final content = await _fetchRemoteServers();
      if (content.isEmpty) return 0;

      var added = 0;
      final known = servers.map((c) => _configIdentity(c)).toSet();
      for (final line in content.split('\n')) {
        final identity = _linkIdentity(line);
        if (identity == null || known.contains(identity)) continue;
        try {
          final imported = await _box.importServerConfigs(line);
          if (imported.isNotEmpty) {
            added++;
            known.add(identity);
          }
        } on SingBoxException {
          // Link tidak valid / format tidak didukung — lewati.
        }
      }

      if (added > 0) {
        await refreshServers();
        if (activeServer == null && servers.isNotEmpty) {
          await _box.setActiveServerConfig(servers.first.id);
          await refreshServers();
        }
      }
      return added;
    } finally {
      updatingServers = false;
      notifyListeners();
    }
  }

  /// Unduh teks config terbaru dari sumber admin via HTTPS.
  Future<String> _fetchRemoteServers() async {
    final client = HttpClient();
    try {
      client.connectionTimeout = const Duration(seconds: 15);
      final request = await client.getUrl(Uri.parse(remoteServersUrl));
      final response =
          await request.close().timeout(const Duration(seconds: 20));
      if (response.statusCode != 200) {
        throw Exception('Gagal memuat update (HTTP ${response.statusCode})');
      }
      final body = await response.transform(utf8.decoder).join();
      return _filterConfigLines(body);
    } finally {
      client.close();
    }
  }

  /// Identitas ringkas profil tersimpan: `nama|host|port`.
  static String _configIdentity(SingBoxServerConfig c) =>
      '${c.name}|${c.server}|${c.port}';

  /// Identitas ringkas sebuah share link: `nama|host|port`.
  /// Mengembalikan null jika link tidak dapat diparse.
  static String? _linkIdentity(String link) {
    try {
      final uri = Uri.parse(link.trim());
      if (uri.host.isEmpty) return null;
      final name = uri.fragment.isEmpty ? '' : Uri.decodeFull(uri.fragment);
      final port = uri.port == 0 ? 443 : uri.port;
      return '$name|${uri.host}|$port';
    } catch (_) {
      return null;
    }
  }

  /// Ping otomatis sekali setelah tunnel tersambung (best-effort).
  Future<void> _autoPing() async {
    try {
      await Future<void>.delayed(const Duration(milliseconds: 800));
      await pingActive();
    } catch (_) {
      // Abaikan kegagalan ping otomatis; pengguna tetap bisa ping manual.
    }
  }

  /// Muat ulang daftar server dan server aktif dari penyimpanan plugin.
  Future<void> refreshServers() async {
    servers = await _box.getServerConfigs();
    activeServer = await _box.getActiveServerConfig();
    notifyListeners();
  }

  /// Connect ke server aktif, atau disconnect jika sedang tersambung.
  ///
  /// Catatan fix: jangan pernah menggantung klik pada `state.status.isActive`
  /// karena status `connected` juga `isActive` — tombol memutus harus tetap
  /// bisa diklik saat tunnel tersambung. Kunci klik hanya lewat [busy].
  Future<void> toggle() async {
    if (busy) return;
    busy = true;
    notifyListeners();
    try {
      if (_box.status.isActive) {
        await _box.disconnect();
        lastPing = null;
      } else {
        state = const SingBoxConnectionState(
          status: SingBoxConnectionStatus.connecting,
        );
        notifyListeners();
        await _box.connectToActiveServer();
      }
    } on SingBoxPermissionException {
      // Pengguna menolak dialog izin VPN; tidak perlu menampilkan error.
    } on SingBoxException catch (e) {
      state = SingBoxConnectionState(
        status: SingBoxConnectionStatus.disconnected,
        error: e.message,
      );
    } finally {
      busy = false;
      await refreshServers();
      notifyListeners();
    }
  }

  /// Connect langsung ke [server] dan menjadikannya server aktif.
  Future<void> connectTo(SingBoxServerConfig server) async {
    if (busy) return;
    busy = true;
    notifyListeners();
    try {
      state = const SingBoxConnectionState(
        status: SingBoxConnectionStatus.connecting,
      );
      notifyListeners();
      await _box.connectToServer(server);
    } on SingBoxPermissionException {
      // Pengguna menolak dialog izin VPN.
    } on SingBoxException catch (e) {
      state = SingBoxConnectionState(
        status: SingBoxConnectionStatus.disconnected,
        error: e.message,
      );
    } finally {
      busy = false;
      await refreshServers();
      notifyListeners();
    }
  }

  /// Jadikan profil [configId] sebagai server aktif. Mengembalikan false jika
  /// id tidak ditemukan.
  Future<bool> setActive(String configId) async {
    final ok = await _box.setActiveServerConfig(configId);
    if (ok) await refreshServers();
    return ok;
  }

  /// Hapus profil server tersimpan.
  Future<void> remove(String configId) async {
    await _box.removeServerConfig(configId);
    if (activeServer?.id == configId) lastPing = null;
    pingResults.remove(configId);
    await refreshServers();
  }

  /// Ping server aktif (HTTP HEAD melalui tunnel).
  Future<void> pingActive() async {
    final result = await _box.pingCurrentServer();
    lastPing = result;
    notifyListeners();
  }

  /// Ping SEMUA server (TCP handshake bila tunnel mati, proxy HEAD bila
  /// tersambung). Hasil disimpan di [pingResults] dan dikirim ke UI segera
  /// setiap satu server selesai diukur. Mengembalikan jumlah server yang
  /// berhasil diukur.
  Future<int> pingAll() async {
    if (pingingAll || servers.isEmpty) return 0;
    pingingAll = true;
    notifyListeners();
    var measured = 0;
    try {
      final targets = List<SingBoxServerConfig>.from(servers);
      await for (final result in _box.pingServers(targets, concurrency: 6)) {
        final id = result.serverId;
        if (id != null) {
          pingResults[id] = result;
          if (result.success) measured++;
        }
        // Sinkronkan juga hasil server aktif agar kartu beranda ikut terupdate.
        if (result.serverId == activeServer?.id) {
          lastPing = result;
        }
        notifyListeners();
      }
    } finally {
      pingingAll = false;
      notifyListeners();
    }
    return measured;
  }

  /// Import config manual dari teks (khas SuryaTunnel): share link
  /// (vless://, vmess://, trojan://, ss://, hysteria2://, tuic://), teks
  /// base64 subscription utuh, atau satu link per baris.
  ///
  /// Baris komentar (`#`, `//`, `;`) dan baris kosong dibuang dulu.
  /// Mengembalikan jumlah profil baru yang berhasil ditambahkan.
  ///
  /// Catatan: `importServerConfigs` hanya mengembalikan profil yang benar-
  /// benar baru (duplikat sudah dilewati oleh plugin), jadi jumlah itu
  /// langsung dipakai sebagai hasil import.
  Future<int> importFromText(String text) async {
    final content = _filterConfigLines(text);
    if (content.isEmpty) return 0;
    final imported = await _box.importServerConfigs(content);
    await refreshServers();
    // Jadikan server pertama aktif bila belum ada server aktif.
    if (activeServer == null && servers.isNotEmpty) {
      await _box.setActiveServerConfig(servers.first.id);
      await refreshServers();
    }
    return imported.length;
  }

  /// Simpan pengaturan baru ke plugin.
  Future<void> updateSettings(SingBoxSettings newSettings) async {
    await _box.saveSettings(newSettings);
    settings = await _box.getSettings();
    notifyListeners();
  }

  @override
  void dispose() {
    _stateSub?.cancel();
    _statsSub?.cancel();
    super.dispose();
  }
}
