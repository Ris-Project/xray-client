import 'dart:async';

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

  /// Hasil ping terakhir terhadap server aktif (null = belum diuji).
  SingBoxPingResult? lastPing;

  StreamSubscription<SingBoxConnectionState>? _stateSub;
  StreamSubscription<SingBoxConnectionStats>? _statsSub;

  /// Mulai mendengarkan stream status & statistik, lalu muat data tersimpan.
  Future<void> init() async {
    _stateSub = _box.watchConnectionState().listen((s) {
      state = s;
      notifyListeners();
    });
    _statsSub = _box.watchConnectionStats().listen((s) {
      stats = s;
      notifyListeners();
    });
    await refreshServers();
    await _ensureDefaultServers();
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

  /// Import satu atau banyak share link (vless://, vmess://, trojan://, ss://,
  /// base64 subscription, URL subscription) dan kembalikan jumlah yang sukses.
  Future<int> importFromText(String content) async {
    final imported = await _box.importServerConfigs(content.trim());
    await refreshServers();
    return imported.length;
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
  Future<void> pingActive() async {
    final result = await _box.pingCurrentServer();
    lastPing = result;
    notifyListeners();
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
