import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/format.dart';
import '../services/vpn_controller.dart';
import '../widgets/status_theme.dart';

/// Tab beranda: status tunnel, tombol connect besar, statistik live,
/// dan informasi server aktif.
class HomeScreen extends StatelessWidget {
  const HomeScreen({super.key, required this.controller});

  final VpnController controller;

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final state = controller.state;
        final stats = controller.stats;
        final scheme = Theme.of(context).colorScheme;
        final statusStyle = statusTheme(context, state.status);

        return SafeArea(
          child: ListView(
            padding: const EdgeInsets.all(16),
            children: [
              // ---------- Kartu status ----------
              Container(
                padding: const EdgeInsets.all(20),
                decoration: BoxDecoration(
                  color: scheme.surfaceContainerHigh,
                  borderRadius: BorderRadius.circular(24),
                ),
                child: Column(
                  children: [
                    Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Icon(
                          statusStyle.icon,
                          color: statusStyle.color,
                          size: 28,
                        ),
                        const SizedBox(width: 10),
                        Text(
                          statusStyle.label,
                          style: TextStyle(
                            fontSize: 20,
                            fontWeight: FontWeight.bold,
                            color: statusStyle.color,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 6),
                    if (state.status.isActive && state.startedAt != null)
                      Text(
                        'Durasi sesi: ${formatDuration(state.duration)}',
                        style: TextStyle(color: scheme.onSurfaceVariant),
                      ),
                    if (state.error != null) ...[
                      const SizedBox(height: 8),
                      Text(
                        state.error!,
                        textAlign: TextAlign.center,
                        style: TextStyle(color: scheme.error, fontSize: 13),
                      ),
                    ],
                    const SizedBox(height: 20),

                    // ---------- Tombol connect / disconnect ----------
                    //
                    // FIX: tombol TIDAK digantikan spinner saat status
                    // "connected". Sebelumnya `isActivelyConnecting` bernilai
                    // true saat tunnel sudah tersambung (karena
                    // `state.status.isActive` ikut menghitung status
                    // connected), sehingga tombol berubah menjadi
                    // CircularProgressIndicator dan tidak bisa diklik untuk
                    // memutuskan koneksi.
                    //
                    // Sekarang: spinner hanya muncul di atas tombol saat ada
                    // operasi yang sedang berjalan (controller.busy), dan
                    // tombol selalu tampil supaya bisa diketuk untuk
                    // memutuskan.
                    SizedBox(
                      width: 132,
                      height: 132,
                      child: Stack(
                        alignment: Alignment.center,
                        children: [
                          FloatingActionButton.large(
                            heroTag: 'connect_btn',
                            // Terkunci hanya saat operasi connect/disconnect
                            // benar-benar sedang berjalan.
                            onPressed: controller.busy
                                ? null
                                : () => controller.toggle(),
                            backgroundColor:
                                state.status ==
                                    SingBoxConnectionStatus.connected
                                ? scheme.errorContainer
                                : scheme.primaryContainer,
                            foregroundColor:
                                state.status ==
                                    SingBoxConnectionStatus.connected
                                ? scheme.onErrorContainer
                                : scheme.onPrimaryContainer,
                            child: Icon(
                              state.status == SingBoxConnectionStatus.connected
                                  ? Icons.power_settings_new
                                  : Icons.bolt,
                              size: 44,
                            ),
                          ),
                          // Ring berputar saat menghubungkan/memutuskan —
                          // hanya mengelilingi tombol, tombol tetap terlihat.
                          if (controller.busy)
                            const SizedBox(
                              width: 132,
                              height: 132,
                              child: CircularProgressIndicator(strokeWidth: 4),
                            ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 8),
                    Text(
                      state.status == SingBoxConnectionStatus.connected
                          ? 'Ketuk untuk memutus'
                          : 'Ketuk untuk menyambungkan',
                      style: TextStyle(
                        color: scheme.onSurfaceVariant,
                        fontSize: 12,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 16),

              // ---------- Statistik live ----------
              _StatsCard(stats: stats, connected: state.status.isActive),
              const SizedBox(height: 16),

              // ---------- Server aktif ----------
              _ActiveServerCard(controller: controller),
              const SizedBox(height: 20),

              // ---------- Kredit developer ----------
              Center(
                child: Text(
                  'Dikembangkan oleh RiswanTSM',
                  style: TextStyle(
                    fontSize: 12,
                    color: scheme.onSurfaceVariant,
                  ),
                ),
              ),
              const SizedBox(height: 8),
            ],
          ),
        );
      },
    );
  }
}

class _StatsCard extends StatelessWidget {
  const _StatsCard({required this.stats, required this.connected});

  final SingBoxConnectionStats stats;
  final bool connected;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: scheme.surfaceContainerHigh,
        borderRadius: BorderRadius.circular(20),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(Icons.speed, size: 18),
              const SizedBox(width: 8),
              Text(
                'Statistik Live',
                style: Theme.of(context).textTheme.titleMedium,
              ),
            ],
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: _StatTile(
                  icon: Icons.arrow_downward,
                  label: 'Unduh',
                  value: formatSpeed(stats.downloadSpeed),
                ),
              ),
              Expanded(
                child: _StatTile(
                  icon: Icons.arrow_upward,
                  label: 'Unggah',
                  value: formatSpeed(stats.uploadSpeed),
                ),
              ),
            ],
          ),
          const Divider(height: 24),
          Row(
            children: [
              Expanded(
                child: _StatTile(
                  icon: Icons.download_done,
                  label: 'Total unduh',
                  value: formatBytes(stats.downloadTotal),
                ),
              ),
              Expanded(
                child: _StatTile(
                  icon: Icons.drive_folder_upload,
                  label: 'Total unggah',
                  value: formatBytes(stats.uploadTotal),
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: _StatTile(
                  icon: Icons.swap_horiz,
                  label: 'Koneksi aktif',
                  value: '${stats.connectionsIn}',
                ),
              ),
              Expanded(
                child: _StatTile(
                  icon: Icons.memory,
                  label: 'Memori core',
                  value: formatBytes(stats.memory),
                ),
              ),
            ],
          ),
          if (!connected) ...[
            const SizedBox(height: 8),
            Text(
              'Statistik mengalir saat tunnel tersambung.',
              style: TextStyle(
                fontSize: 12,
                color: scheme.onSurfaceVariant,
                fontStyle: FontStyle.italic,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _StatTile extends StatelessWidget {
  const _StatTile({
    required this.icon,
    required this.label,
    required this.value,
  });

  final IconData icon;
  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Row(
      children: [
        Icon(icon, size: 16, color: scheme.onSurfaceVariant),
        const SizedBox(width: 8),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                label,
                style: TextStyle(fontSize: 12, color: scheme.onSurfaceVariant),
              ),
              Text(
                value,
                style: const TextStyle(
                  fontSize: 16,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _ActiveServerCard extends StatelessWidget {
  const _ActiveServerCard({required this.controller});

  final VpnController controller;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final server = controller.activeServer;
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: scheme.surfaceContainerHigh,
        borderRadius: BorderRadius.circular(20),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(Icons.dns, size: 18),
              const SizedBox(width: 8),
              Text(
                'Server Aktif',
                style: Theme.of(context).textTheme.titleMedium,
              ),
              const Spacer(),
              TextButton.icon(
                onPressed:
                    controller.state.status == SingBoxConnectionStatus.connected
                    ? () => controller.pingActive()
                    : null,
                icon: const Icon(Icons.network_check, size: 18),
                label: const Text('Ping'),
              ),
            ],
          ),
          const SizedBox(height: 4),
          Text(
            server?.name ?? 'Belum ada server dipilih',
            style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
          ),
          const SizedBox(height: 4),
          Text(
            server == null
                ? 'Buka tab Server untuk menambahkan config'
                : '${server.protocol} @ ${server.server}:${server.port}',
            style: TextStyle(color: scheme.onSurfaceVariant, fontSize: 13),
          ),
          if (controller.lastPing != null) ...[
            const SizedBox(height: 8),
            Text(
              controller.lastPing!.success
                  ? 'Latency: ${formatLatency(controller.lastPing!.ping)}'
                  : 'Ping gagal: ${controller.lastPing!.errorMessage ?? "tidak diketahui"}',
              style: TextStyle(
                fontSize: 13,
                color: controller.lastPing!.success
                    ? scheme.primary
                    : scheme.error,
              ),
            ),
          ],
        ],
      ),
    );
  }
}
