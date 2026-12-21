import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/format.dart';
import '../services/vpn_controller.dart';
import '../widgets/status_theme.dart';

/// Tab beranda gaya NetMod: status koneksi, tombol connect besar di tengah,
/// statistik kecepatan live, dan kartu server aktif.
class HomeScreen extends StatelessWidget {
  const HomeScreen({super.key, required this.controller, this.onOpenServers});

  final VpnController controller;

  /// Dipanggil saat pengguna mengetuk kartu server aktif (pindah ke tab
  /// Server).
  final VoidCallback? onOpenServers;

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final state = controller.state;
        final stats = controller.stats;
        final scheme = Theme.of(context).colorScheme;
        final statusStyle = statusTheme(context, state.status);
        final connected = state.status == SingBoxConnectionStatus.connected;

        return SafeArea(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: [
              // ---------- Header aplikasi ----------
              Row(
                children: [
                  Container(
                    padding: const EdgeInsets.all(9),
                    decoration: BoxDecoration(
                      color: scheme.primary.withValues(alpha: 0.16),
                      shape: BoxShape.circle,
                    ),
                    child: Icon(Icons.shield, color: scheme.primary, size: 24),
                  ),
                  const SizedBox(width: 12),
                  const Text(
                    'Xray Tunnel',
                    style: TextStyle(
                      fontSize: 20,
                      fontWeight: FontWeight.w800,
                      color: Colors.white,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 20),

              // ---------- Pil status ----------
              Center(
                child: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 16,
                    vertical: 8,
                  ),
                  decoration: BoxDecoration(
                    color: scheme.surfaceContainerHigh,
                    borderRadius: BorderRadius.circular(999),
                    border: Border.all(
                      color: statusStyle.color.withValues(alpha: 0.45),
                    ),
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Icon(statusStyle.icon, size: 18, color: statusStyle.color),
                      const SizedBox(width: 8),
                      Text(
                        statusStyle.label,
                        style: TextStyle(
                          color: statusStyle.color,
                          fontWeight: FontWeight.w700,
                          fontSize: 14,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
              if (connected && state.startedAt != null) ...[
                const SizedBox(height: 8),
                Center(
                  child: Text(
                    'Durasi sesi: ${formatDuration(state.duration)}',
                    style: TextStyle(
                      color: scheme.onSurfaceVariant,
                      fontSize: 13,
                    ),
                  ),
                ),
              ],
              if (state.error != null) ...[
                const SizedBox(height: 8),
                Center(
                  child: Text(
                    state.error!,
                    textAlign: TextAlign.center,
                    style: TextStyle(color: scheme.error, fontSize: 13),
                  ),
                ),
              ],
              const SizedBox(height: 28),

              // ---------- Tombol connect / disconnect besar ----------
              _ConnectButton(controller: controller, connected: connected),
              const SizedBox(height: 10),
              Center(
                child: Text(
                  connected
                      ? 'Ketuk untuk memutus'
                      : 'Ketuk untuk menyambungkan',
                  style: TextStyle(
                    color: scheme.onSurfaceVariant,
                    fontSize: 12,
                  ),
                ),
              ),
              const SizedBox(height: 24),

              // ---------- Kecepatan live ----------
              Row(
                children: [
                  Expanded(
                    child: _SpeedTile(
                      icon: Icons.south,
                      label: 'Unduh',
                      value: formatSpeed(stats.downloadSpeed),
                      color: const Color(0xFF60A5FA),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: _SpeedTile(
                      icon: Icons.north,
                      label: 'Unggah',
                      value: formatSpeed(stats.uploadSpeed),
                      color: const Color(0xFF4ADE80),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              Center(
                child: Text(
                  'Total: ${formatBytes(stats.downloadTotal)} '
                  'unduh • ${formatBytes(stats.uploadTotal)} unggah',
                  style: TextStyle(
                    color: scheme.onSurfaceVariant,
                    fontSize: 12,
                  ),
                ),
              ),
              const SizedBox(height: 16),

              // ---------- Kartu server aktif ----------
              _ActiveServerCard(
                controller: controller,
                connected: connected,
                onOpenServers: onOpenServers,
              ),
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
            ],
          ),
        );
      },
    );
  }
}

/// Tombol bulat besar gaya NetMod: merah saat terputus, hijau saat
/// terhubung, dengan ring spinner saat operasi berjalan.
///
/// Tombol TIDAK hilang saat busy — hanya dinonaktifkan — supaya selalu bisa
/// diketuk untuk memutus koneksi.
class _ConnectButton extends StatelessWidget {
  const _ConnectButton({required this.controller, required this.connected});

  final VpnController controller;
  final bool connected;

  @override
  Widget build(BuildContext context) {
    final accent = connected ? const Color(0xFF22C55E) : const Color(0xFFE53935);
    return Center(
      child: SizedBox(
        width: 208,
        height: 208,
        child: Stack(
          alignment: Alignment.center,
          children: [
            // Cincin luar dekoratif.
            Container(
              width: 208,
              height: 208,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                border: Border.all(color: accent.withValues(alpha: 0.35)),
                color: accent.withValues(alpha: 0.06),
              ),
            ),
            // Bintik ring berputar saat ada operasi.
            if (controller.busy)
              const SizedBox(
                width: 208,
                height: 208,
                child: CircularProgressIndicator(strokeWidth: 4),
              ),
            // Tombol utama.
            Material(
              color: Colors.transparent,
              child: InkWell(
                customBorder: const CircleBorder(),
                onTap: controller.busy ? null : () => controller.toggle(),
                child: Container(
                  width: 148,
                  height: 148,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    gradient: LinearGradient(
                      begin: Alignment.topLeft,
                      end: Alignment.bottomRight,
                      colors: [
                        accent.withValues(alpha: 0.85),
                        accent,
                      ],
                    ),
                    boxShadow: [
                      BoxShadow(
                        color: accent.withValues(alpha: 0.35),
                        blurRadius: 28,
                        spreadRadius: 2,
                      ),
                    ],
                  ),
                  child: Icon(
                    connected ? Icons.power_settings_new : Icons.bolt,
                    size: 60,
                    color: Colors.white,
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Kartu kecepatan ringkas (unduh / unggah).
class _SpeedTile extends StatelessWidget {
  const _SpeedTile({
    required this.icon,
    required this.label,
    required this.value,
    required this.color,
  });

  final IconData icon;
  final String label;
  final String value;
  final Color color;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: scheme.surfaceContainerHigh,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: Colors.white.withValues(alpha: 0.06)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(icon, size: 16, color: color),
              const SizedBox(width: 8),
              Text(
                label,
                style: TextStyle(
                  fontSize: 12,
                  color: scheme.onSurfaceVariant,
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            value,
            style: const TextStyle(
              fontSize: 20,
              fontWeight: FontWeight.w700,
              color: Colors.white,
            ),
          ),
        ],
      ),
    );
  }
}

/// Kartu server aktif gaya NetMod: nama server + alamat + tombol ping.
/// Diketuk untuk membuka tab Server.
class _ActiveServerCard extends StatelessWidget {
  const _ActiveServerCard({
    required this.controller,
    required this.connected,
    this.onOpenServers,
  });

  final VpnController controller;
  final bool connected;
  final VoidCallback? onOpenServers;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final server = controller.activeServer;
    return Card(
      child: ListTile(
        onTap: onOpenServers,
        contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
        leading: Icon(Icons.dns, color: scheme.primary),
        title: Text(
          server?.name ?? 'Belum ada server dipilih',
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(
            fontWeight: FontWeight.w700,
            color: Colors.white,
          ),
        ),
        subtitle: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const SizedBox(height: 2),
            Text(
              server == null
                  ? 'Ketuk untuk memilih server'
                  : '${server.protocol} @ ${server.server}:${server.port}',
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(color: scheme.onSurfaceVariant, fontSize: 13),
            ),
            if (controller.lastPing != null) ...[
              const SizedBox(height: 2),
              Text(
                controller.lastPing!.success
                    ? 'Latency: ${formatLatency(controller.lastPing!.ping)}'
                    : 'Ping gagal: ${controller.lastPing!.errorMessage ?? "tidak diketahui"}',
                style: TextStyle(
                  fontSize: 13,
                  color: controller.lastPing!.success
                      ? const Color(0xFF4ADE80)
                      : scheme.error,
                ),
              ),
            ],
          ],
        ),
        trailing: TextButton.icon(
          onPressed:
              controller.state.status == SingBoxConnectionStatus.connected
              ? () => controller.pingActive()
              : null,
          icon: const Icon(Icons.network_check, size: 18),
          label: const Text('Ping'),
        ),
      ),
    );
  }
}
