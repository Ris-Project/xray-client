import 'package:flutter/services.dart' show Clipboard;
import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/format.dart';
import '../services/vpn_controller.dart';

/// Halaman Config gaya SuryaTunnel:
/// - tombol IMPORT CLIPBOARD (tempel share link vless://, vmess://, dsb.)
/// - tombol Tempel manual (dialog teks multi-baris)
/// - tombol Update server (tarik daftar terbaru dari admin)
/// - tombol Ping semua + hasil latency berwarna per kartu server
/// - daftar server: pilih aktif, connect cepat, hapus
class ConfigScreen extends StatelessWidget {
  const ConfigScreen({super.key, required this.controller});

  final VpnController controller;

  /// Warna chip latency: hijau cepat, kuning sedang, merah lambat.
  static Color latencyColor(SingBoxPingResult? result) {
    if (result == null || !result.success) {
      return Colors.white24;
    }
    final ms = result.ping;
    if (ms <= 150) return const Color(0xFF22C55E);
    if (ms <= 300) return const Color(0xFFFBBF24);
    return const Color(0xFFEF4444);
  }

  Future<void> _importClipboard(BuildContext context) async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final data = await Clipboard.getData(Clipboard.kTextPlain);
      final text = data?.text ?? '';
      if (text.trim().isEmpty) {
        messenger.showSnackBar(
          const SnackBar(content: Text('Clipboard kosong — salin config dulu')),
        );
        return;
      }
      final added = await controller.importFromText(text);
      messenger.showSnackBar(
        SnackBar(
          content: Text(
            added > 0
                ? 'Import berhasil: $added server baru ditambahkan'
                : 'Tidak ada server baru (semua sudah ada / tidak valid)',
          ),
        ),
      );
    } catch (_) {
      messenger.showSnackBar(
        const SnackBar(content: Text('Gagal import config dari clipboard')),
      );
    }
  }

  Future<void> _pasteManual(BuildContext context) async {
    final controllerCtrl = TextEditingController();
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Tempel config'),
        content: SizedBox(
          width: double.maxFinite,
          child: TextField(
            controller: controllerCtrl,
            maxLines: 8,
            autofocus: true,
            decoration: const InputDecoration(
              hintText:
                  'vless://...  vmess://...  trojan://...  ss://...\n'
                  '(satu link per baris, boleh base64 subscription)',
              border: OutlineInputBorder(),
            ),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Batal'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Import'),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    if (!context.mounted) return;
    final messenger = ScaffoldMessenger.of(context);
    try {
      final added = await controller.importFromText(controllerCtrl.text);
      messenger.showSnackBar(
        SnackBar(
          content: Text(
            added > 0
                ? 'Import berhasil: $added server baru ditambahkan'
                : 'Tidak ada server baru (semua sudah ada / tidak valid)',
          ),
        ),
      );
    } catch (_) {
      messenger.showSnackBar(
        const SnackBar(content: Text('Gagal import config — format tidak dikenal')),
      );
    }
  }

  Future<void> _updateFromAdmin(BuildContext context) async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final added = await controller.updateServersFromRemote();
      messenger.showSnackBar(
        SnackBar(
          content: Text(
            added > 0
                ? 'Update berhasil: $added server baru ditambahkan'
                : 'Daftar server sudah terbaru',
          ),
        ),
      );
    } catch (_) {
      messenger.showSnackBar(
        const SnackBar(
          content: Text(
            'Gagal memuat update server — periksa koneksi internet',
          ),
        ),
      );
    }
  }

  Future<void> _pingAll(BuildContext context) async {
    final messenger = ScaffoldMessenger.of(context);
    await controller.pingAll();
    messenger.showSnackBar(
      const SnackBar(content: Text('Ping semua server selesai')),
    );
  }

  Future<void> _confirmDelete(
    BuildContext context,
    SingBoxServerConfig server,
  ) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Hapus config?'),
        content: Text('"${server.name}" akan dihapus dari daftar.'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Batal'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: Theme.of(dialogContext).colorScheme.error,
            ),
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Hapus'),
          ),
        ],
      ),
    );
    if (confirmed == true) {
      await controller.remove(server.id);
    }
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final scheme = Theme.of(context).colorScheme;
        final servers = controller.servers;

        return SafeArea(
          child: Column(
            children: [
              // ---------- Baris aksi ----------
              Padding(
                padding: const EdgeInsets.fromLTRB(12, 8, 12, 4),
                child: Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    ActionChip(
                      avatar: const Icon(
                        Icons.content_paste,
                        size: 18,
                        color: Color(0xFF38BDF8),
                      ),
                      label: const Text('Import clipboard'),
                      onPressed: () => _importClipboard(context),
                    ),
                    ActionChip(
                      avatar: const Icon(
                        Icons.edit_note,
                        size: 18,
                        color: Color(0xFF38BDF8),
                      ),
                      label: const Text('Tempel'),
                      onPressed: () => _pasteManual(context),
                    ),
                    ActionChip(
                      avatar: controller.pingingAll
                          ? const SizedBox(
                              width: 16,
                              height: 16,
                              child: CircularProgressIndicator(
                                strokeWidth: 2,
                              ),
                            )
                          : const Icon(
                              Icons.speed,
                              size: 18,
                              color: Color(0xFF22C55E),
                            ),
                      label: Text(controller.pingingAll ? 'Ping...' : 'Ping semua'),
                      onPressed: controller.pingingAll
                          ? null
                          : () => _pingAll(context),
                    ),
                    ActionChip(
                      avatar: controller.updatingServers
                          ? const SizedBox(
                              width: 16,
                              height: 16,
                              child: CircularProgressIndicator(
                                strokeWidth: 2,
                              ),
                            )
                          : const Icon(
                              Icons.sync,
                              size: 18,
                              color: Color(0xFFA855F7),
                            ),
                      label: Text(
                        controller.updatingServers
                            ? 'Update...'
                            : 'Update server',
                      ),
                      onPressed: controller.updatingServers
                          ? null
                          : () => _updateFromAdmin(context),
                    ),
                  ],
                ),
              ),
              Expanded(
                child: servers.isEmpty
                    ? Center(
                        child: Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Icon(
                              Icons.dns_outlined,
                              size: 64,
                              color: scheme.onSurfaceVariant,
                            ),
                            const SizedBox(height: 12),
                            const Text('Belum ada config'),
                            const SizedBox(height: 4),
                            Text(
                              'Salin link config dari admin lalu tekan\n'
                              '"Import clipboard", atau "Tempel" manual.\n'
                              'Server bawaan admin juga muncul otomatis.',
                              textAlign: TextAlign.center,
                              style: TextStyle(
                                color: scheme.onSurfaceVariant,
                                fontSize: 13,
                              ),
                            ),
                          ],
                        ),
                      )
                    : ListView.builder(
                        padding: const EdgeInsets.fromLTRB(12, 4, 12, 24),
                        itemCount: servers.length,
                        itemBuilder: (context, index) {
                          final server = servers[index];
                          return _ServerCard(
                            server: server,
                            controller: controller,
                            onDelete: () => _confirmDelete(context, server),
                            latencyColor: latencyColor(
                              controller.pingResults[server.id],
                            ),
                            latencyText: _latencyText(
                              controller.pingResults[server.id],
                            ),
                          );
                        },
                      ),
              ),
            ],
          ),
        );
      },
    );
  }

  /// Teks chip latency untuk satu server.
  String _latencyText(SingBoxPingResult? result) {
    if (result == null) return 'ping -';
    return result.success ? formatLatency(result.ping) : 'ping gagal';
  }
}

/// Kartu satu server: badge protokol, nama, host:port, chip latency,
/// tombol connect cepat dan hapus.
class _ServerCard extends StatelessWidget {
  const _ServerCard({
    required this.server,
    required this.controller,
    required this.onDelete,
    required this.latencyColor,
    required this.latencyText,
  });

  final SingBoxServerConfig server;
  final VpnController controller;
  final VoidCallback onDelete;
  final Color latencyColor;
  final String latencyText;

  @override
  Widget build(BuildContext context) {
    final isActive = controller.activeServer?.id == server.id;
    return Card(
      margin: const EdgeInsets.symmetric(vertical: 6),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(14),
        side: BorderSide(
          color: isActive
              ? const Color(0xFF38BDF8).withValues(alpha: 0.7)
              : Colors.white.withValues(alpha: 0.10),
          width: isActive ? 1.6 : 1,
        ),
      ),
      child: InkWell(
        borderRadius: BorderRadius.circular(14),
        onTap: () async {
          await controller.setActive(server.id);
        },
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
          child: Row(
            children: [
              // Radio pilih server aktif.
              Icon(
                isActive
                    ? Icons.radio_button_checked
                    : Icons.radio_button_off,
                color: isActive
                    ? const Color(0xFF38BDF8)
                    : Colors.white.withValues(alpha: 0.45),
              ),
              const SizedBox(width: 10),
              // Badge protokol.
              Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 8,
                  vertical: 4,
                ),
                decoration: BoxDecoration(
                  color: const Color(0xFF38BDF8).withValues(alpha: 0.14),
                  borderRadius: BorderRadius.circular(8),
                  border: Border.all(
                    color: const Color(0xFF38BDF8).withValues(alpha: 0.5),
                  ),
                ),
                child: Text(
                  server.protocol.toUpperCase(),
                  style: const TextStyle(
                    fontSize: 10.5,
                    fontWeight: FontWeight.w800,
                    color: Color(0xFF7DD3FC),
                    letterSpacing: 0.5,
                  ),
                ),
              ),
              const SizedBox(width: 10),
              // Nama + host:port.
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      server.name,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontSize: 14.5,
                        fontWeight: FontWeight.w700,
                        color: isActive
                            ? const Color(0xFF7DD3FC)
                            : Colors.white,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      '${server.server}:${server.port}',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontSize: 12,
                        color: Colors.white.withValues(alpha: 0.55),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              // Chip latency.
              Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 8,
                  vertical: 4,
                ),
                decoration: BoxDecoration(
                  color: latencyColor.withValues(alpha: 0.14),
                  borderRadius: BorderRadius.circular(999),
                  border: Border.all(
                    color: latencyColor.withValues(alpha: 0.6),
                  ),
                ),
                child: Text(
                  latencyText,
                  style: TextStyle(
                    fontSize: 11,
                    fontWeight: FontWeight.w700,
                    color: latencyColor == Colors.white24
                        ? Colors.white54
                        : latencyColor,
                  ),
                ),
              ),
              const SizedBox(width: 4),
              // Menu connect cepat + hapus.
              PopupMenuButton<String>(
                tooltip: 'Menu',
                icon: const Icon(Icons.more_vert, color: Colors.white54),
                onSelected: (value) async {
                  if (value == 'connect') {
                    await controller.connectTo(server);
                  } else if (value == 'delete') {
                    onDelete();
                  }
                },
                itemBuilder: (context) => const [
                  PopupMenuItem(
                    value: 'connect',
                    child: Row(
                      children: [
                        Icon(Icons.play_arrow, size: 20),
                        SizedBox(width: 10),
                        Text('Connect cepat'),
                      ],
                    ),
                  ),
                  PopupMenuItem(
                    value: 'delete',
                    child: Row(
                      children: [
                        Icon(Icons.delete_outline, size: 20),
                        SizedBox(width: 10),
                        Text('Hapus'),
                      ],
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}
