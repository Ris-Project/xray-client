import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/vpn_controller.dart';

/// Tab daftar server: import share link / subscription, pilih server aktif,
/// connect cepat, dan hapus profil.
class ServersScreen extends StatelessWidget {
  const ServersScreen({super.key, required this.controller});

  final VpnController controller;

  Future<void> _showImportDialog(BuildContext context) async {
    final fieldController = TextEditingController();
    final formKey = GlobalKey<FormState>();
    bool importing = false;

    await showDialog<void>(
      context: context,
      barrierDismissible: false,
      builder: (dialogContext) => StatefulBuilder(
        builder: (dialogContext, setDialogState) => AlertDialog(
          title: const Text('Import Server'),
          content: Form(
            key: formKey,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'Tempel share link (vless://, vmess://, trojan://, ss://, '
                  'hysteria2://) satu per baris, teks base64, atau URL '
                  'subscription.',
                  style: TextStyle(fontSize: 13),
                ),
                const SizedBox(height: 12),
                TextFormField(
                  controller: fieldController,
                  maxLines: 6,
                  autofocus: true,
                  decoration: const InputDecoration(
                    hintText: 'vless://uuid@1.2.3.4:443?...',
                    border: OutlineInputBorder(),
                  ),
                  validator: (v) => (v == null || v.trim().isEmpty)
                      ? 'Isi config terlebih dahulu'
                      : null,
                ),
              ],
            ),
          ),
          actions: [
            TextButton(
              onPressed: importing ? null : () => Navigator.pop(dialogContext),
              child: const Text('Batal'),
            ),
            FilledButton(
              onPressed: importing
                  ? null
                  : () async {
                      if (!formKey.currentState!.validate()) return;
                      setDialogState(() => importing = true);
                      try {
                        final count = await controller.importFromText(
                          fieldController.text,
                        );
                        if (!dialogContext.mounted) return;
                        Navigator.pop(dialogContext);
                        ScaffoldMessenger.of(context).showSnackBar(
                          SnackBar(
                            content: Text(
                              count > 0
                                  ? 'Berhasil import $count server'
                                  : 'Tidak ada server valid yang ditemukan',
                            ),
                          ),
                        );
                      } on SingBoxConfigException catch (e) {
                        setDialogState(() => importing = false);
                        if (!dialogContext.mounted) return;
                        ScaffoldMessenger.of(context).showSnackBar(
                          SnackBar(
                            content: Text('Config tidak valid: ${e.message}'),
                          ),
                        );
                      } on SingBoxSubscriptionException catch (e) {
                        setDialogState(() => importing = false);
                        if (!dialogContext.mounted) return;
                        ScaffoldMessenger.of(context).showSnackBar(
                          SnackBar(
                            content: Text('Subscription gagal: ${e.message}'),
                          ),
                        );
                      } on SingBoxException catch (e) {
                        setDialogState(() => importing = false);
                        if (!dialogContext.mounted) return;
                        ScaffoldMessenger.of(context).showSnackBar(
                          SnackBar(content: Text('Import gagal: ${e.message}')),
                        );
                      }
                    },
              child: importing
                  ? const SizedBox(
                      width: 18,
                      height: 18,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Text('Import'),
            ),
          ],
        ),
      ),
    );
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
          appBar: AppBar(title: const Text('Server')),
          floatingActionButton: FloatingActionButton.extended(
            heroTag: 'import_btn',
            onPressed: () => _showImportDialog(context),
            icon: const Icon(Icons.add),
            label: const Text('Import'),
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
                        'Server bawaan dari admin otomatis muncul di sini.\n'
                        'Jika masih kosong, tekan Import lalu tempel\n'
                        'share link vless:// yang diberikan admin.',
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
                  padding: const EdgeInsets.fromLTRB(12, 8, 12, 96),
                  itemCount: servers.length,
                  itemBuilder: (context, index) {
                    final server = servers[index];
                    final isActive = controller.activeServer?.id == server.id;
                    return Card(
                      color: isActive
                          ? scheme.primaryContainer.withValues(alpha: 0.3)
                          : null,
                      child: ListTile(
                        leading: Icon(
                          isActive ? Icons.check_circle : Icons.shield_outlined,
                          color: isActive
                              ? scheme.primary
                              : scheme.onSurfaceVariant,
                        ),
                        title: Text(
                          server.name,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                        subtitle: Text(
                          '${server.protocol} @ ${server.server}:${server.port}',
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
