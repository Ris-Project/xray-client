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

  /// true saat tes ping server aktif sedang berjalan.
  ///
  /// Dipakai UI untuk menampilkan indikator berputar di kartu ping dan
  /// mencegah klik ganda saat pengukuran masih berjalan.
  bool pinging = false;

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
    // ==== SETUP JARINGAN — mengikuti pengaturan bawaan aplikasi tunnel
    // yang TERBUKTI jalan (SFA / NekoBox / Hiddify), bukan tambalan ====
    //
    // 1. FAKE-IP — semua jawaban DNS diberikan instan dari cache lokal
    //    (198.18.0.0/15) dan NAMA DOMAIN dikirim ke server tunnel
    //    (resolusi dilakukan di sisi server, persis seperti v2rayNG /
    //    NekoBox). Dengan ini DNS TIDAK lagi bergantung pada jalur DNS
    //    lewat tunnel yang bisa mati di server tertentu — penyebab paling
    //    sering status "connected" tapi situs/YouTube tidak membuka.
    //    Bonus: koneksi ke CDN video dipilih oleh server (geolokasi
    //    server), bukan oleh resolver 1.1.1.1.
    //
    // 2. STRICT_ROUTE OFF — default aplikasi tunnel yang jalan. Ketat
    //    (true) membuat sebagian perangkat/jaringan seluler (464xlat,
    //    DNS operator) kehilangan koneksi untuk sebagian aplikasi.
    //
    // 3. QUIC (HTTP/3) TIDAK diblokir & dual-stack — sejak v1.0.5 QUIC
    //    diblokir dan IPv6 ditolak, padahal di aplikasi lain (dengan akun
    //    yang sama) YouTube berjalan lewat QUIC. Keduanya dikembalikan ke
    //    default. Jika UDP tidak dirusak server, YouTube langsung pakai
    //    QUIC; jika rusak, YouTube otomatis jatuh ke TCP (teruji kirim
    //    ~3 MB/s lewat config yang sama).
    _box.configOptions = const SingBoxConfigOptions(
      dns: SingBoxDnsOptions(fakeIp: true),
      tun: SingBoxTunOptions(strictRoute: false),
    );
    try {
      await _box.updateRoutingRules(
        (rules) => rules.copyWith(
          // Aplikasi ini sendiri TIDAK masuk tunnel (TUN exclude_package):
          // fetch daftar server admin berjalan langsung lewat internet
          // normal, sehingga "Update server" tetap berhasil bahkan saat
          // tunnel sedang mati atau tersambung ke server yang bermasalah.
          bypassApps: const ['com.example.xray_client_starter'],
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
          // Tag 'admin': profil dari file bawaan ikut dikelola sinkronisasi
          // (dihapus/diganti otomatis saat admin memperbarui daftar).
          final imported = await _box.importServerConfigs(
            content,
            subscriptionId: adminSubscriptionId,
          );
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

  /// Sinkronkan daftar server dengan daftar terbaru dari admin
  /// ([remoteServersUrl]) — MENGANTIKAN daftar milik admin di perangkat.
  ///
  /// Perbandingan memakai SIDIK JARI link penuh (uuid, host, port, path,
  /// semua param — tanpa nama). Akibatnya admin boleh mengganti ISI link
  /// dengan nama yang sama (rotasi UUID/path yang lazim pada penyedia
  /// server): profil lama terdeteksi versi lama, dihapus, dan profil baru
  /// masuk otomatis — tidak ada lagi server mati yang bertahan diam-diam.
  ///
  /// Langkahnya:
  /// 1. Link admin yang belum ada di perangkat diimport (ditandai milik
  ///    admin lewat [adminSubscriptionId]).
  /// 2. Profil lama perangkat yang cocok dengan link admin diadopsi
  ///    (ditandai admin) supaya ikut terkelola mulai sekarang.
  /// 3. Profil milik admin yang tidak ada lagi di daftar terbaru DIHAPUS
  ///    otomatis — server lama lenyap sendiri, aplikasi tidak pernah
  ///    tersambung ke server mati.
  /// 4. Pilihan server aktif dipertahankan bila profilnya masih ada. Jika
  ///    server aktif terhapus (diganti admin), server pertama daftar
  ///    terbaru dijadikan aktif dan tunnel yang sedang jalan di-restart.
  ///
  /// Mengembalikan `(jumlahDitambahkan, jumlahDihapus)`. Melempar exception
  /// jika jaringan gagal.
  Future<(int, int)> updateServersFromRemote() async {
    if (updatingServers) return (0, 0);
    updatingServers = true;
    notifyListeners();
    final activeIdBefore = activeServer?.id;
    try {
      final content = await _fetchRemoteServers();
      if (content.isEmpty) return (0, 0);

      // Semua outbound dari daftar admin (link per baris, base64,
      // subscription), urut sesuai file.
      final remoteOutbounds = _parseRemoteOutbounds(content);
      final remoteFingerprints = <String>[]; // urut, unik
      final remoteLegacyIdentities = <String>{};
      for (final outbound in remoteOutbounds) {
        final fingerprint = outboundFingerprint(outbound.json);
        if (fingerprint != null && !remoteFingerprints.contains(fingerprint)) {
          remoteFingerprints.add(fingerprint);
        }
      }
      for (final line in content.split('\n')) {
        final legacy = linkIdentity(line.trim());
        if (legacy != null) remoteLegacyIdentities.add(legacy);
      }

      // 1) Import link admin yang belum ada di perangkat (dedup pakai
      //    sidik jari penuh — ganti UUID/path dengan nama sama terdeteksi).
      var added = 0;
      final known = {
        for (final config in servers) ?configFingerprint(config),
      };
      for (final outbound in remoteOutbounds) {
        final fingerprint = outboundFingerprint(outbound.json);
        if (fingerprint == null || known.contains(fingerprint)) continue;
        try {
          final imported = await _box.importServerConfigs(
            SingBoxShareLink.toLink(outbound.json),
            subscriptionId: adminSubscriptionId,
          );
          if (imported.isNotEmpty) {
            added++;
            known.add(fingerprint);
          }
        } on SingBoxException {
          // Link tidak valid / format tidak didukung — lewati.
        }
      }
      await refreshServers();

      // 2) Adopsi profil legacy dari versi lama aplikasi: profil yang cocok
      //    dengan link admin (sidik jari ATAU nama|host|port) ditandai
      //    milik admin supaya sinkronisasi berikutnya mengelolanya.
      var adopted = false;
      for (final config in servers) {
        if (config.subscriptionId != null) continue;
        final matchesAdmin =
            remoteLegacyIdentities.contains(configIdentity(config)) ||
            remoteFingerprints.contains(configFingerprint(config));
        if (!matchesAdmin) continue;
        try {
          await _box.updateServerConfig(_taggedAdmin(config));
          adopted = true;
        } on SingBoxException {
          // Profil bermasalah diabaikan.
        }
      }
      if (adopted) await refreshServers();

      // 3) Hapus profil milik admin yang tidak ada lagi di daftar terbaru
      //    — termasuk profil legacy yang diadopsi di langkah 2 lalu diganti
      //    admin dengan isi link baru (rotasi UUID/path).
      var removed = 0;
      for (final id in staleAdminConfigIds(
        servers,
        remoteFingerprints: remoteFingerprints.toSet(),
        remoteLegacyIdentities: remoteLegacyIdentities,
      )) {
        try {
          await _box.removeServerConfig(id);
          removed++;
        } on SingBoxException {
          // Profil bermasalah diabaikan; dicoba lagi saat sinkronisasi
          // berikutnya.
        }
      }
      await refreshServers();

      // 4) Pertahankan pilihan server aktif; hanya pindah bila profil
      //    server aktif terhapus dari daftar admin.
      final activeStillExists =
          activeIdBefore != null &&
          servers.any((config) => config.id == activeIdBefore);
      if ((added > 0 || removed > 0) && !activeStillExists) {
        SingBoxServerConfig? pick;
        for (final fingerprint in remoteFingerprints) {
          for (final config in servers) {
            if (configFingerprint(config) == fingerprint) {
              pick = config;
              break;
            }
          }
          if (pick != null) break;
        }
        pick ??= servers.isEmpty ? null : servers.first;
        if (pick != null && pick.id != activeIdBefore) {
          await _box.setActiveServerConfig(pick.id);
          await refreshServers();
          // Tunnel sedang jalan? Restart diam-diam agar langsung memakai
          // server terbaru tanpa perlu disconnect manual.
          if (_box.status.isActive && !busy) {
            try {
              await _box.disconnect();
              await _box.connectToActiveServer();
            } on SingBoxException {
              // Biarkan pengguna menekan tombol Connect secara manual.
            }
          }
        }
      }
      return (added, removed);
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

  /// Tag subscription yang menandai profil sebagai MILIK ADMIN — hanya
  /// profil bertag inilah yang dihapus otomatis saat sinkronisasi.
  static const String adminSubscriptionId = 'admin';

  /// Salinan [config] bertanda milik admin (untuk adopsi profil legacy).
  static SingBoxServerConfig _taggedAdmin(SingBoxServerConfig config) =>
      SingBoxServerConfig(
        id: config.id,
        name: config.name,
        config: config.config,
        protocol: config.protocol,
        server: config.server,
        port: config.port,
        enabled: config.enabled,
        link: config.link,
        subscriptionId: adminSubscriptionId,
      );

  /// Parse seluruh isi daftar admin menjadi outbound (link per baris,
  /// blob base64, JSON). Baris tidak valid dilewati; gagal total
  /// mengembalikan daftar kosong.
  static List<SingBoxOutbound> _parseRemoteOutbounds(String content) {
    try {
      return SingBoxShareLink.parseSubscription(content);
    } catch (_) {
      return const [];
    }
  }

  /// Sidik jari SEBUAH OUTBOUND: JSON dinormalisasi (kunci terurut,
  /// `tag`/nama dibuang) sehingga link yang isinya sama menghasilkan
  /// string yang sama, dan perubahan UUID/host/port/path/param TERDETEKSI
  /// meski nama servernya sama. Nama sengaja diabaikan: ganti nama saja
  /// tidak perlu membuat profil baru.
  static String? outboundFingerprint(Map<String, dynamic> outbound) {
    try {
      final withoutTag = Map<String, dynamic>.of(outbound)..remove('tag');
      return jsonEncode(_canonicalJson(withoutTag));
    } catch (_) {
      return null;
    }
  }

  /// Sidik jari link admin; null bila link tidak dapat diparse.
  static String? linkFingerprint(String link) {
    final outbound = SingBoxShareLink.tryParse(link);
    if (outbound == null) return null;
    return outboundFingerprint(outbound.json);
  }

  /// Sidik jari profil tersimpan; null untuk config penuh (bukan outbound
  /// tunggal) karena profil semacam itu tidak bisa dibandingkan dengan
  /// link admin.
  static String? configFingerprint(SingBoxServerConfig config) {
    final outbound = config.outbound;
    if (outbound == null) return null;
    return outboundFingerprint(outbound);
  }

  /// Salin JSON dengan kunci Map terurut agar jsonEncode stabil.
  static Object? _canonicalJson(dynamic value) {
    if (value is Map) {
      final keys = value.keys.map((key) => '$key').toList()..sort();
      return {
        for (final key in keys) key: _canonicalJson(value[key]),
      };
    }
    if (value is List) return [for (final item in value) _canonicalJson(item)];
    return value;
  }

  /// Identitas ringkas profil tersimpan: `nama|host|port`.
  ///
  /// Dipakai hanya untuk ADOPSI profil legacy dari versi lama aplikasi
  /// (yang belum punya sidik jari); perbandingan utama memakai
  /// [configFingerprint].
  static String configIdentity(SingBoxServerConfig c) =>
      '${c.name}|${c.server}|${c.port}';

  /// Identitas ringkas sebuah share link: `nama|host|port`.
  /// Mengembalikan null jika link tidak dapat diparse (termasuk baris
  /// komentar / teks biasa yang kebetulan terlihat seperti authority URI).
  static String? linkIdentity(String link) {
    try {
      final uri = Uri.parse(link.trim());
      final host = uri.host;
      // Host valid tidak pernah berisi spasi atau percent-encoding; ini
      // menyaring baris komentar bergaya `// teks` yang di-parse Uri
      // sebagai authority.
      if (host.isEmpty || host.contains('%') || host.contains(' ')) {
        return null;
      }
      final name = uri.fragment.isEmpty ? '' : Uri.decodeFull(uri.fragment);
      final port = uri.port == 0 ? 443 : uri.port;
      return '$name|$host|$port';
    } catch (_) {
      return null;
    }
  }

  /// Identitas semua link valid dalam teks daftar admin, urut sesuai file
  /// (server pertama = server utama admin), duplikat dibuang. Baris komentar
  /// (`#`, `//`, `;`) dan baris kosong diabaikan.
  static Set<String> remoteIdentitiesOf(String content) {
    final identities = <String>{};
    for (final line in content.split('\n')) {
      final trimmed = line.trim();
      if (trimmed.isEmpty ||
          trimmed.startsWith('#') ||
          trimmed.startsWith('//') ||
          trimmed.startsWith(';')) {
        continue;
      }
      final identity = linkIdentity(trimmed);
      if (identity != null) identities.add(identity);
    }
    return identities;
  }

  /// Sidik jari semua link valid dalam teks daftar admin, urut sesuai
  /// file, duplikat dibuang. Dipakai untuk mendeteksi server baru/lama
  /// dan perubahan isi link.
  static List<String> remoteFingerprintsOf(String content) {
    final fingerprints = <String>[];
    for (final outbound in _parseRemoteOutbounds(content)) {
      final fingerprint = outboundFingerprint(outbound.json);
      if (fingerprint != null && !fingerprints.contains(fingerprint)) {
        fingerprints.add(fingerprint);
      }
    }
    return fingerprints;
  }

  /// Id profil yang DIHAPUS otomatis saat sinkronisasi: profil milik admin
  /// ([adminSubscriptionId]) yang sidik jarinya tidak ada di daftar
  /// terbaru, PLUS profil legacy tanpa tanda yang identitasnya
  /// (nama|host|port) masih ada di daftar admin tapi isinya sudah diganti
  /// (admin merotasi UUID/path pada link bernama sama). Profil tanpa
  /// hubungan apa pun dengan daftar admin dibiarkan.
  static List<String> staleAdminConfigIds(
    List<SingBoxServerConfig> configs, {
    required Set<String> remoteFingerprints,
    required Set<String> remoteLegacyIdentities,
  }) => [
    for (final config in configs)
      if (_isAdminStale(config, remoteFingerprints, remoteLegacyIdentities))
        config.id,
  ];

  static bool _isAdminStale(
    SingBoxServerConfig config,
    Set<String> remoteFingerprints,
    Set<String> remoteLegacyIdentities,
  ) {
    final fingerprint = configFingerprint(config);
    if (fingerprint != null && remoteFingerprints.contains(fingerprint)) {
      return false; // masih ada di daftar admin terbaru.
    }
    if (config.subscriptionId == adminSubscriptionId) return true;
    return remoteLegacyIdentities.contains(configIdentity(config));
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
    await refreshServers();
  }

  /// Ping server aktif (HTTP HEAD melalui tunnel).
  ///
  /// Bisa dipanggil berulang kali dari UI (kartu ping bisa diklik): setiap
  /// klik mengukur ulang latency dan memperbarui angka `ms` di layar.
  /// Selama pengukuran berjalan [pinging] bernilai true; hasil lama tetap
  /// ditampilkan sampai hasil baru siap. Jika pengukuran gagal, hasilnya
  /// ditandai Gagal (bukan melempar exception ke UI).
  Future<void> pingActive() async {
    if (pinging) return;
    pinging = true;
    notifyListeners();
    try {
      final result = await _box.pingCurrentServer();
      lastPing = result;
    } on SingBoxException catch (e) {
      lastPing = SingBoxPingResult.failure(e.message);
    } finally {
      pinging = false;
      notifyListeners();
    }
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
