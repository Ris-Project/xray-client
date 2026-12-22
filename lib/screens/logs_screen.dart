import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/vpn_controller.dart';

/// Tab log: menampilkan buffer log live dari engine sing-box.
///
/// Format tampilan mengikuti gaya log VPN yang bersih seperti referensi
/// admin:
///
///     [03:37:28] Start service
///     [03:37:28] Bind SOCKS port 1080
///
/// - Setiap baris diawali jam `[HH:MM:SS]`, tanpa label level
///   (`[ERROR]` / `[WARN]`) dan tanpa warna merah, supaya log selalu rapi.
/// - Event APLIKASI (berhasil tersambung / terputus) muncul dengan pesan
///   khas "Diconect ke Xray Tunnel RiswanTSM" dalam warna KUNING.
class LogsScreen extends StatefulWidget {
  const LogsScreen({super.key, required this.controller});

  final VpnController controller;

  @override
  State<LogsScreen> createState() => _LogsScreenState();
}

class _LogsScreenState extends State<LogsScreen> {
  /// Scroll otomatis ke baris log terbaru (paling bawah), gaya log aplikasi.
  final ScrollController _scroll = ScrollController();

  /// Warna kuning untuk pesan event aplikasi (konek / disconnect).
  static const Color _eventYellow = Color(0xFFFFEB3B);

  /// Pesan engine yang TIDAK perlu ditampilkan agar log tetap bersih:
  /// noise ping/latency probe dan pesan rutin probe server.
  static final RegExp _noise = RegExp(
    r'^(ping|latency|probe|urltest|healthcheck|stat(istic)?s?)\b',
    caseSensitive: false,
  );

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  /// Roll ke bawah setelah daftar log diperbarui, supaya baris terbaru
  /// langsung terlihat tanpa di-scroll manual.
  void _autoScroll() {
    if (!_scroll.hasClients) return;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!_scroll.hasClients || !_scroll.position.hasContentDimensions) {
        return;
      }
      _scroll.jumpTo(_scroll.position.maxScrollExtent);
    });
  }

  /// Jam format `[HH:MM:SS]` dari waktu pesan diterima engine.
  String _clock(DateTime at) {
    String two(int n) => n.toString().padLeft(2, '0');
    return '${two(at.hour)}:${two(at.minute)}:${two(at.second)}';
  }

  /// TRUE jika baris log adalah noise ping/probe yang mau disembunyikan.
  bool _isNoise(SingBoxLogEntry entry) => _noise.hasMatch(entry.plainMessage);

  /// Gabungan log engine + event aplikasi (konek/disconnect), urut waktu.
  ///
  /// PERBAIKAN v1.0.7: sebelumnya filter noise TERBALIK
  /// (`.where(_isNoise)`) sehingga hampir semua log tersaring habis dan
  /// halaman selalu tampak "Belum ada log" walau engine berjalan. Sekarang
  /// baris noise yang dibuang, log biasa tetap tampil.
  List<SingBoxLogEntry> _mergedEntries(List<SingBoxLogEntry> engine) {
    final merged = <SingBoxLogEntry>[
      ...engine.where((entry) => !_isNoise(entry)),
      ...widget.controller.appLogEvents,
    ]..sort((a, b) => a.receivedAt.compareTo(b.receivedAt));
    return merged;
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      // Latar solid: halaman ini dibuka sebagai route penuh dari tab About,
      // di luar background peta dunia.
      backgroundColor: const Color(0xFF04122B),
      appBar: AppBar(
        title: const Text('Log Engine'),
        actions: [
          IconButton(
            tooltip: 'Bersihkan log',
            icon: const Icon(Icons.delete_sweep_outlined),
            onPressed: () async {
              await SingBox.instance.clearLogs();
              if (context.mounted) {
                ScaffoldMessenger.of(context).showSnackBar(
                  const SnackBar(content: Text('Log dibersihkan')),
                );
              }
            },
          ),
        ],
      ),
      // ListenableBuilder: rebuild juga saat controller menambah event
      // aplikasi (konek / disconnect) supaya pesan kuning langsung muncul.
      body: ListenableBuilder(
        listenable: widget.controller,
        builder: (context, _) => StreamBuilder<List<SingBoxLogEntry>>(
          stream: SingBox.instance.watchLogBuffer(maxEntries: 500),
          builder: (context, snapshot) {
            final entries = _mergedEntries(
              snapshot.data ?? const <SingBoxLogEntry>[],
            );
            // Identitas baris event aplikasi (untuk warna kuning).
            final appEvents = Set<SingBoxLogEntry>.identity()
              ..addAll(widget.controller.appLogEvents);
            if (entries.isEmpty) {
              return Center(
                child: Text(
                  'Belum ada log.\nLog muncul saat engine berjalan.',
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    color: Theme.of(context).colorScheme.onSurfaceVariant,
                  ),
                ),
              );
            }
            _autoScroll();
            return ListView.separated(
              controller: _scroll,
              padding: const EdgeInsets.all(12),
              itemCount: entries.length,
              separatorBuilder: (_, _) => const Divider(height: 1),
              itemBuilder: (context, index) {
                final entry = entries[index];
                final isAppEvent = appEvents.contains(entry);
                return Padding(
                  padding: const EdgeInsets.symmetric(vertical: 4),
                  child: Text.rich(
                    TextSpan(
                      children: [
                        // Jam kejadian: [HH:MM:SS] — seperti contoh log admin.
                        TextSpan(
                          text: '[${_clock(entry.receivedAt)}] ',
                          style: TextStyle(
                            color: isAppEvent
                                ? _eventYellow.withValues(alpha: 0.75)
                                : Colors.white.withValues(alpha: 0.55),
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                        // Isi pesan: putih bersih untuk log engine, KUNING
                        // untuk event aplikasi (konek / disconnect).
                        TextSpan(
                          text: entry.plainMessage,
                          style: TextStyle(
                            color: isAppEvent
                                ? _eventYellow
                                : Colors.white.withValues(alpha: 0.92),
                            fontWeight: isAppEvent
                                ? FontWeight.w800
                                : FontWeight.normal,
                          ),
                        ),
                      ],
                    ),
                    style: const TextStyle(
                      fontFamily: 'monospace',
                      fontSize: 12,
                    ),
                  ),
                );
              },
            );
          },
        ),
      ),
    );
  }
}
