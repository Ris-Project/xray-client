import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/vpn_controller.dart';

/// Halaman Log gaya SuryaTunnel: buffer log live dari engine sing-box.
///
/// Format tampilan log VPN yang bersih:
///
///     [03:37:28] Start service
///     [03:37:28] Bind SOCKS port 1080
///
/// Setiap baris diawali jam `[HH:MM:SS]`, lalu isi pesannya — TANPA label
/// level (`[ERROR]` / `[WARN]`) di depan, supaya log selalu rapi.
class LogsScreen extends StatefulWidget {
  const LogsScreen({super.key, required this.controller});

  final VpnController controller;

  @override
  State<LogsScreen> createState() => _LogsScreenState();
}

class _LogsScreenState extends State<LogsScreen> {
  /// Scroll otomatis ke baris log terbaru (paling bawah).
  final ScrollController _scroll = ScrollController();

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

  /// Roll ke bawah setelah daftar log diperbarui.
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

  /// Baris log yang bersih: buang noise ping/probe.
  bool _isNoise(SingBoxLogEntry entry) => _noise.hasMatch(entry.plainMessage);

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        // ---------- Toolbar log ----------
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.end,
            children: [
              TextButton.icon(
                onPressed: () async {
                  await SingBox.instance.clearLogs();
                  if (context.mounted) {
                    ScaffoldMessenger.of(context).showSnackBar(
                      const SnackBar(content: Text('Log dibersihkan')),
                    );
                  }
                },
                icon: const Icon(Icons.delete_sweep_outlined, size: 18),
                label: const Text('Bersihkan log'),
              ),
            ],
          ),
        ),
        const Divider(height: 1),
        // ---------- Isi log ----------
        Expanded(
          child: StreamBuilder<List<SingBoxLogEntry>>(
            stream: SingBox.instance.watchLogBuffer(maxEntries: 500),
            builder: (context, snapshot) {
              final entries = (snapshot.data ?? const <SingBoxLogEntry>[])
                  .where(_isNoise)
                  .toList(growable: false);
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
                  return Padding(
                    padding: const EdgeInsets.symmetric(vertical: 4),
                    child: Text.rich(
                      TextSpan(
                        children: [
                          // Jam kejadian: [HH:MM:SS].
                          TextSpan(
                            text: '[${_clock(entry.receivedAt)}] ',
                            style: TextStyle(
                              color: Colors.white.withValues(alpha: 0.55),
                              fontWeight: FontWeight.bold,
                            ),
                          ),
                          // Isi pesan: satu warna bersih tanpa label level.
                          TextSpan(
                            text: entry.plainMessage,
                            style: TextStyle(
                              color: Colors.white.withValues(alpha: 0.92),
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
      ],
    );
  }
}
