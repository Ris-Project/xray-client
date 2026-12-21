import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/vpn_controller.dart';

/// Tab log: menampilkan buffer log live dari engine sing-box.
class LogsScreen extends StatelessWidget {
  const LogsScreen({super.key, required this.controller});

  final VpnController controller;

  Color _levelColor(BuildContext context, SingBoxLogLevel level) {
    final scheme = Theme.of(context).colorScheme;
    switch (level) {
      case SingBoxLogLevel.error:
        return scheme.error;
      case SingBoxLogLevel.warn:
        return Colors.orangeAccent;
      default:
        return scheme.onSurfaceVariant;
    }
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
      body: StreamBuilder<List<SingBoxLogEntry>>(
        stream: SingBox.instance.watchLogBuffer(maxEntries: 500),
        builder: (context, snapshot) {
          final entries = snapshot.data ?? const <SingBoxLogEntry>[];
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
          return ListView.separated(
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
                      TextSpan(
                        text: '[${entry.level.name.toUpperCase()}] ',
                        style: TextStyle(
                          color: _levelColor(context, entry.level),
                          fontWeight: FontWeight.bold,
                        ),
                      ),
                      TextSpan(text: entry.plainMessage),
                    ],
                  ),
                  style: const TextStyle(fontFamily: 'monospace', fontSize: 12),
                ),
              );
            },
          );
        },
      ),
    );
  }
}
