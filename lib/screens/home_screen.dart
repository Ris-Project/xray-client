import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/format.dart';
import '../services/vpn_controller.dart';
import '../widgets/glass_card.dart';

/// Beranda gaya SuryaTunnel:
/// - status besar di tengah (DISCONNECTED / CONNECTING / CONNECTED)
/// - tombol power bulat besar dengan cincin glow
/// - timer sesi di bawah tombol
/// - kartu server aktif + ping (ketuk untuk membuka Config)
/// - kecepatan Download / Upload / Total
/// - tombol Connect/Disconnect + tombol Log
class HomeScreen extends StatelessWidget {
  const HomeScreen({
    super.key,
    required this.controller,
    this.onOpenConfig,
    this.onOpenLogs,
  });

  final VpnController controller;

  /// Dipanggil saat kartu server dituk (pindah ke halaman Config).
  final VoidCallback? onOpenConfig;

  /// Dipanggil saat tombol Log dituk (pindah ke halaman Log).
  final VoidCallback? onOpenLogs;

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final state = controller.state;
        final stats = controller.stats;
        final scheme = Theme.of(context).colorScheme;
        final connected = state.status == SingBoxConnectionStatus.connected;

        return SafeArea(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: [
              const SizedBox(height: 8),

              // ---------- Status + tombol power ----------
              Center(
                child: Column(
                  children: [
                    Text(
                      _statusLabel(state.status),
                      style: TextStyle(
                        fontSize: 26,
                        fontWeight: FontWeight.w800,
                        letterSpacing: 2,
                        color: _statusColor(state.status),
                      ),
                    ),
                    const SizedBox(height: 22),
                    _ConnectButton(controller: controller, connected: connected),
                    const SizedBox(height: 16),
                    Text(
                      _sessionClock(state),
                      style: TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w700,
                        color: Colors.white.withValues(alpha: 0.75),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 22),

              // ---------- Kartu server aktif ----------
              _ServerInfoCard(
                controller: controller,
                connected: connected,
                onOpenConfig: onOpenConfig,
              ),
              const SizedBox(height: 12),

              // ---------- Kecepatan live ----------
              Row(
                children: [
                  Expanded(
                    child: _MiniStat(
                      icon: Icons.north,
                      iconColor: const Color(0xFF38BDF8),
                      label: 'Upload',
                      value: formatSpeed(stats.uploadSpeed),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: _MiniStat(
                      icon: Icons.south,
                      iconColor: const Color(0xFF22C55E),
                      label: 'Download',
                      value: formatSpeed(stats.downloadSpeed),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: _MiniStat(
                      icon: Icons.donut_small,
                      iconColor: const Color(0xFFA855F7),
                      label: 'Total',
                      value: formatBytes(
                        stats.downloadTotal + stats.uploadTotal,
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 20),

              // ---------- Tombol connect + log ----------
              _ConnectPillButton(controller: controller, connected: connected),
              const SizedBox(height: 10),
              _LogGhostButton(onOpenLogs: onOpenLogs),
              if (state.error != null) ...[
                const SizedBox(height: 12),
                Center(
                  child: Text(
                    state.error!,
                    textAlign: TextAlign.center,
                    style: TextStyle(color: scheme.error, fontSize: 13),
                  ),
                ),
              ],
            ],
          ),
        );
      },
    );
  }

  /// Label status kapital seperti tampilan SuryaTunnel.
  String _statusLabel(SingBoxConnectionStatus status) {
    switch (status) {
      case SingBoxConnectionStatus.connected:
        return 'CONNECTED';
      case SingBoxConnectionStatus.connecting:
        return 'CONNECTING...';
      case SingBoxConnectionStatus.disconnecting:
        return 'DISCONNECTING...';
      case SingBoxConnectionStatus.disconnected:
        return 'DISCONNECTED';
    }
  }

  /// Warna status: hijau tersambung, amber proses, merah terputus.
  Color _statusColor(SingBoxConnectionStatus status) {
    switch (status) {
      case SingBoxConnectionStatus.connected:
        return const Color(0xFF22C55E);
      case SingBoxConnectionStatus.connecting:
      case SingBoxConnectionStatus.disconnecting:
        return const Color(0xFFFBBF24);
      case SingBoxConnectionStatus.disconnected:
        return const Color(0xFFEF4444);
    }
  }

  /// Timer sesi "HH:MM:SS".
  String _sessionClock(SingBoxConnectionState state) {
    String two(int n) => n.toString().padLeft(2, '0');
    final d = state.status.isActive ? state.duration : Duration.zero;
    return '${two(d.inHours)}:${two(d.inMinutes % 60)}:${two(d.inSeconds % 60)}';
  }
}

/// Tombol power bulat besar dengan dua cincin, glow, dan ring berputar saat
/// operasi berjalan. Tombol TIDAK hilang saat busy — hanya dinonaktifkan —
/// supaya selalu bisa diketuk untuk memutus koneksi.
class _ConnectButton extends StatelessWidget {
  const _ConnectButton({required this.controller, required this.connected});

  final VpnController controller;
  final bool connected;

  @override
  Widget build(BuildContext context) {
    final glow = connected
        ? const Color(0xFF22C55E)
        : const Color(0xFF38BDF8).withValues(alpha: 0.75);
    return Center(
      child: SizedBox(
        width: 236,
        height: 236,
        child: Stack(
          alignment: Alignment.center,
          children: [
            // Cincin glow terluar.
            Container(
              width: 236,
              height: 236,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: glow.withValues(alpha: 0.05),
                border: Border.all(
                  color: glow.withValues(alpha: 0.22),
                ),
              ),
            ),
            // Cincin kedua.
            Container(
              width: 200,
              height: 200,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                border: Border.all(
                  color: glow.withValues(alpha: 0.45),
                  width: 1.5,
                ),
              ),
            ),
            // Ring berputar saat operasi berjalan.
            if (controller.busy)
              const SizedBox(
                width: 236,
                height: 236,
                child: CircularProgressIndicator(strokeWidth: 4),
              ),
            // Tombol utama.
            Material(
              color: Colors.transparent,
              child: InkWell(
                customBorder: const CircleBorder(),
                onTap: controller.busy ? null : () => controller.toggle(),
                child: Container(
                  width: 168,
                  height: 168,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: const Color(0xFF121A2B),
                    border: Border.all(color: glow, width: 4),
                    boxShadow: [
                      BoxShadow(
                        color: glow.withValues(alpha: 0.5),
                        blurRadius: 40,
                        spreadRadius: 4,
                      ),
                    ],
                  ),
                  child: Icon(
                    Icons.power_settings_new,
                    size: 64,
                    color: connected ? const Color(0xFF86EFAC) : Colors.white,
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

/// Kartu server aktif: badge protokol + nama + host:port + ping.
/// Ketuk untuk membuka halaman Config.
class _ServerInfoCard extends StatelessWidget {
  const _ServerInfoCard({
    required this.controller,
    required this.connected,
    this.onOpenConfig,
  });

  final VpnController controller;
  final bool connected;
  final VoidCallback? onOpenConfig;

  @override
  Widget build(BuildContext context) {
    final server = controller.activeServer;
    final ping = controller.lastPing;
    return GlassCard(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
      onTap: onOpenConfig,
      child: Row(
        children: [
          // Ikon server + badge centang hijau.
          Stack(
            clipBehavior: Clip.none,
            children: [
              Container(
                width: 52,
                height: 52,
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(14),
                  gradient: const LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [Color(0xFF38BDF8), Color(0xFF1D6FE0)],
                  ),
                ),
                child: const Icon(Icons.dns, color: Colors.white, size: 26),
              ),
              Positioned(
                right: -4,
                bottom: -4,
                child: Container(
                  padding: const EdgeInsets.all(2),
                  decoration: const BoxDecoration(
                    color: Color(0xFF121A2B),
                    shape: BoxShape.circle,
                  ),
                  child: Icon(
                    connected ? Icons.check_circle : Icons.radio_button_off,
                    size: 18,
                    color: connected
                        ? const Color(0xFF22C55E)
                        : Colors.white38,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Server',
                  style: TextStyle(
                    fontSize: 11,
                    color: Colors.white.withValues(alpha: 0.65),
                  ),
                ),
                Text(
                  server?.name ?? 'Belum ada server',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 16,
                    fontWeight: FontWeight.w800,
                    color: Colors.white,
                  ),
                ),
                Text(
                  server == null
                      ? 'Ketuk untuk memilih'
                      : '${server.protocol.toUpperCase()} · ${server.server}:${server.port}',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    fontSize: 13,
                    color: Colors.white.withValues(alpha: 0.65),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 10),
          Container(width: 1, height: 44, color: Colors.white24),
          const SizedBox(width: 12),
          Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Icon(
                    Icons.signal_cellular_alt,
                    size: 18,
                    color: ping != null && ping.success
                        ? const Color(0xFF22C55E)
                        : Colors.white54,
                  ),
                  const SizedBox(width: 6),
                  Text(
                    'Ping',
                    style: TextStyle(
                      fontSize: 12,
                      color: Colors.white.withValues(alpha: 0.65),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 2),
              Text(
                ping == null
                    ? '-'
                    : ping.success
                    ? formatLatency(ping.ping)
                    : 'Gagal',
                style: TextStyle(
                  fontSize: 15,
                  fontWeight: FontWeight.w800,
                  color: ping != null && ping.success
                      ? const Color(0xFF4ADE80)
                      : Colors.white70,
                ),
              ),
            ],
          ),
          const Icon(Icons.chevron_right, color: Colors.white54),
        ],
      ),
    );
  }
}

/// Kartu statistik mini (Upload / Download / Total).
class _MiniStat extends StatelessWidget {
  const _MiniStat({
    required this.icon,
    required this.iconColor,
    required this.label,
    required this.value,
  });

  final IconData icon;
  final Color iconColor;
  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return GlassCard(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
      child: Column(
        children: [
          Container(
            width: 30,
            height: 30,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: iconColor.withValues(alpha: 0.18),
              border: Border.all(color: iconColor.withValues(alpha: 0.6)),
            ),
            child: Icon(icon, size: 15, color: iconColor),
          ),
          const SizedBox(height: 8),
          Text(
            label,
            style: TextStyle(
              fontSize: 11,
              color: scheme.onSurfaceVariant,
            ),
          ),
          const SizedBox(height: 2),
          Text(
            value,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w800,
              color: Colors.white,
            ),
          ),
        ],
      ),
    );
  }
}

/// Tombol pill Connect/Disconnect besar di bawah beranda.
class _ConnectPillButton extends StatelessWidget {
  const _ConnectPillButton({
    required this.controller,
    required this.connected,
  });

  final VpnController controller;
  final bool connected;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 54,
      child: DecoratedBox(
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(999),
          gradient: connected
              ? const LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [Color(0xFF34D399), Color(0xFF15803D)],
                )
              : const LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [Color(0xFF4CC9F8), Color(0xFF1D6FE0)],
                ),
          boxShadow: [
            BoxShadow(
              color: connected
                  ? const Color(0xFF22C55E).withValues(alpha: 0.4)
                  : const Color(0xFF38BDF8).withValues(alpha: 0.4),
              blurRadius: 24,
              offset: const Offset(0, 6),
            ),
          ],
        ),
        child: InkWell(
          borderRadius: BorderRadius.circular(999),
          onTap: controller.busy ? null : () => controller.toggle(),
          child: Center(
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                if (controller.busy)
                  const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(
                      strokeWidth: 2,
                      color: Colors.white,
                    ),
                  )
                else
                  Icon(
                    connected ? Icons.power_off : Icons.power,
                    size: 20,
                    color: Colors.white,
                  ),
                const SizedBox(width: 10),
                Text(
                  connected ? 'Disconnect' : 'Connect',
                  style: const TextStyle(
                    fontSize: 17,
                    fontWeight: FontWeight.w800,
                    color: Colors.white,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Tombol sekunder untuk membuka halaman Log.
class _LogGhostButton extends StatelessWidget {
  const _LogGhostButton({this.onOpenLogs});

  final VoidCallback? onOpenLogs;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 46,
      child: OutlinedButton.icon(
        style: OutlinedButton.styleFrom(
          side: BorderSide(color: Colors.white.withValues(alpha: 0.25)),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(999),
          ),
        ),
        onPressed: onOpenLogs,
        icon: const Icon(Icons.terminal, size: 18, color: Colors.white70),
        label: const Text(
          'Lihat Log',
          style: TextStyle(
            fontSize: 14,
            fontWeight: FontWeight.w600,
            color: Colors.white70,
          ),
        ),
      ),
    );
  }
}
