import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/vpn_controller.dart';

/// Tab daftar server: daftar otomatis dari admin, tombol "Update server",
/// pilih server aktif, connect cepat, dan hapus profil.
///
/// Import manual sengaja DIHILANGKAN — satu-satunya sumber server adalah
/// config admin: dibundel di APK saat build dan diperbarui otomatis dari
/// sumber remote setiap aplikasi dibuka / tombol update ditekan.
class ServersScreen extends StatelessWidget {
  const ServersScreen({super.key, required this.controller});

  final VpnController controller;

  /// Tarik daftar server terbaru dari sumber admin — server lama yang sudah
  /// tidak ada di daftar admin ikut terhapus otomatis.
  Future<void> _updateFromAdmin(BuildContext context) async {
    try {
      final (added, removed) = await controller.updateServersFromRemote();
      if (!context.mounted) return;
      final message = switch ((added, removed)) {
        (0, 0) => 'Daftar server sudah terbaru',
        (_, 0) => 'Update berhasil: $added server baru ditambahkan',
        (0, _) => 'Update berhasil: $removed server lama dihapus',
        (_, _) => 'Update berhasil: $added server baru ditambahkan, '
            '$removed server lama dihapus',
      };
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(message)),
      );
    } catch (_) {
      if (!context.mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'Gagal memuat update server — periksa koneksi internet',
          ),
        ),
      );
    }
  }

  Future<void> _confirmDelete(
    BuildContext context,
    SingBoxServerConfig server,
  ) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Hapus server?'),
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
        return Scaffold(
          appBar: AppBar(
            title: const Text('Server'),
            actions: [
              TextButton.icon(
                onPressed: controller.updatingServers
                    ? null
                    : () => _updateFromAdmin(context),
                icon: controller.updatingServers
                    ? const SizedBox(
                        width: 16,
                        height: 16,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.sync, size: 18),
                label: const Text('Update server'),
              ),
              const SizedBox(width: 4),
            ],
          ),
          body: servers.isEmpty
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
                      const Text('Belum ada server'),
                      const SizedBox(height: 4),
                      Text(
                        'Server dari admin otomatis muncul di sini.\n'
                        'Tekan tombol "Update server" di atas untuk\n'
                        'menarik daftar terbaru, atau buka ulang aplikasi.',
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
                  padding: const EdgeInsets.fromLTRB(12, 8, 12, 110),
                  itemCount: servers.length,
                  itemBuilder: (context, index) {
                    final server = servers[index];
                    final isActive = controller.activeServer?.id == server.id;
                    return Card(
                      color: isActive
                          ? scheme.primaryContainer.withValues(alpha: 0.4)
                          : null,
                      child: ListTile(
                        leading: Icon(
                          isActive ? Icons.check_circle : Icons.shield_outlined,
                          color: isActive
                              ? scheme.primary
                              : scheme.onSurfaceVariant,
                        ),
                        // HANYA NAMA: alamat server (contoh:
                        // "vless @ bakrie.ac.id:443") sengaja disembunyikan
                        // supaya daftar tampil bersih dan rapi.
                        title: Text(
                          server.name,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                        onTap: () async {
                          // Pilih sebagai aktif, lalu langsung connect.
                          await controller.setActive(server.id);
                          if (controller.state.status !=
                              SingBoxConnectionStatus.connected) {
                            await controller.connectTo(server);
                          }
                        },
                        trailing: PopupMenuButton<String>(
                          onSelected: (value) async {
                            if (value == 'activate') {
                              await controller.setActive(server.id);
                            } else if (value == 'delete') {
                              await _confirmDelete(context, server);
                            }
                          },
                          itemBuilder: (context) => [
                            const PopupMenuItem(
                              value: 'activate',
                              child: ListTile(
                                leading: Icon(Icons.star_outline),
                                title: Text('Jadikan aktif'),
                                contentPadding: EdgeInsets.zero,
                                dense: true,
                              ),
                            ),
                            const PopupMenuItem(
                              value: 'delete',
                              child: ListTile(
                                leading: Icon(Icons.delete_outline),
                                title: Text('Hapus'),
                                contentPadding: EdgeInsets.zero,
                                dense: true,
                              ),
                            ),
                          ],
                        ),
                      ),
                    );
                  },
                ),
        );
      },
    );
  }
}
