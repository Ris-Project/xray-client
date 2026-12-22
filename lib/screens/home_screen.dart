import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/format.dart';
import '../services/vpn_controller.dart';
import '../widgets/glass_card.dart';

/// Tab beranda gaya "Xray Tunneling": background peta dunia transparan,
/// tombol power besar dengan glow di tengah, kartu server + ping,
/// tiga kartu statistik, dan tombol Connect/Disconnect biru.
class HomeScreen extends StatelessWidget {
  const HomeScreen({super.key, required this.controller, this.onOpenServers});

  final VpnController controller;

  /// Dipanggil saat kartu server / ikon pengaturan dituk (pindah tab).
  final VoidCallback? onOpenServers;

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
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 130),
            children: [
              _buildHeader(context),
              const SizedBox(height: 24),
              _ConnectButton(controller: controller, connected: connected),
              const SizedBox(height: 20),
              _ServerInfoCard(
                controller: controller,
                connected: connected,
                onOpenServers: onOpenServers,
              ),
              const SizedBox(height: 12),
              Row(
                children: [
                  Expanded(
                    child: _MiniStat(
                      icon: Icons.north,
                      iconColor: const Color(0xFFE8867C),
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
              const SizedBox(height: 22),
              _ConnectPillButton(controller: controller, connected: connected),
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

  /// Header: logo X + nama aplikasi + tagline + chip Premium + ikon setelan.
  Widget _buildHeader(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const _XLogo(),
        const SizedBox(width: 12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Text.rich(
                TextSpan(
                  children: [
                    TextSpan(text: 'NetMod\n'),
                    TextSpan(
                      text: 'Pro',
                      style: TextStyle(
                        color: Color(0xFFE2574C),
                        fontStyle: FontStyle.italic,
                      ),
                    ),
                  ],
                  style: TextStyle(
                    fontSize: 21,
                    height: 1.05,
                    fontWeight: FontWeight.w800,
                    color: Color(0xFF1F2937),
                  ),
                ),
              ),
              const SizedBox(height: 4),
              Text(
                'Fast · Secure · Stable',
                style: TextStyle(
                  fontSize: 12,
                  color: const Color(0xFF1F2937).withValues(alpha: 0.6),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(width: 8),
        // Chip Premium (hiasan).
        InkWell(
          borderRadius: BorderRadius.circular(999),
          onTap: () {
            ScaffoldMessenger.of(context).showSnackBar(
              const SnackBar(
                content: Text(
                  'Versi Premium — hubungi admin: RiswanTSM',
                ),
              ),
            );
          },
          child: Container(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
            decoration: BoxDecoration(
              color: const Color(0xFFFFD54F).withValues(alpha: 0.14),
              borderRadius: BorderRadius.circular(999),
              border: Border.all(
                color: const Color(0xFFFFC53D).withValues(alpha: 0.6),
              ),
            ),
            child: const Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(Icons.workspace_premium, size: 16, color: Color(0xFFB45309)),
                SizedBox(width: 6),
                Text(
                  'Premium',
                  style: TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                    color: Color(0xFFB45309),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(width: 8),
        // Ikon setelan -> pindah ke tab About.
        IconButton(
          tooltip: 'Setelan',
          onPressed: onOpenServers,
          icon: const Icon(Icons.settings_outlined, color: Color(0xFF1F2937)),
        ),
      ],
    );
  }
}

/// Marka "N" ala NetMod: kotak coral dengan huruf N putih miring.
class _XLogo extends StatelessWidget {
  const _XLogo();

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 52,
      height: 52,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(14),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFFEE6C5F), Color(0xFFC24135)],
        ),
        boxShadow: [
          BoxShadow(
            color: const Color(0xFFE2574C).withValues(alpha: 0.35),
            blurRadius: 14,
            offset: const Offset(0, 4),
          ),
        ],
      ),
      alignment: Alignment.center,
      child: const Text(
        'N',
        style: TextStyle(
          fontSize: 30,
          height: 1.0,
          fontWeight: FontWeight.w900,
          fontStyle: FontStyle.italic,
          color: Colors.white,
        ),
      ),
    );
  }
}

/// Tombol power bulat besar dengan glow biru, status, dan timer sesi.
///
/// Tombol TIDAK hilang saat busy — hanya dinonaktifkan — supaya selalu bisa
/// diketuk untuk memutus koneksi.
class _ConnectButton extends StatelessWidget {
  const _ConnectButton({required this.controller, required this.connected});

  final VpnController controller;
  final bool connected;

  String _fmtClock(Duration d) {
    String two(int n) => n.toString().padLeft(2, '0');
    return '${two(d.inHours)}:${two(d.inMinutes % 60)}:${two(d.inSeconds % 60)}';
  }

  @override
  Widget build(BuildContext context) {
    final state = controller.state;
    final glow = connected
        ? const Color(0xFF22C55E)
        : const Color(0xFFE2574C).withValues(alpha: 0.65);
    return Center(
      child: SizedBox(
        width: 252,
        height: 252,
        child: Stack(
          alignment: Alignment.center,
          children: [
            // Cincin glow terluar.
            Container(
              width: 252,
              height: 252,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: const Color(0xFFE2574C).withValues(alpha: 0.05),
                border: Border.all(
                  color: const Color(0xFFEE6C5F).withValues(alpha: 0.22),
                ),
              ),
            ),
            // Cincin kedua.
            Container(
              width: 214,
              height: 214,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                border: Border.all(
                  color: const Color(0xFFEE6C5F).withValues(alpha: 0.45),
                  width: 1.5,
                ),
              ),
            ),
            // Ring berputar saat operasi berjalan.
            if (controller.busy)
              const SizedBox(
                width: 252,
                height: 252,
                child: CircularProgressIndicator(strokeWidth: 4),
              ),
            // Tombol utama.
            Material(
              color: Colors.transparent,
              child: InkWell(
                customBorder: const CircleBorder(),
                onTap: controller.busy ? null : () => controller.toggle(),
                child: Container(
                  width: 182,
                  height: 182,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: const Color(0xFFFFFFFF),
                    border: Border.all(color: glow, width: 4),
                    boxShadow: [
                      BoxShadow(
                        color: glow.withValues(alpha: 0.55),
                        blurRadius: 42,
                        spreadRadius: 4,
                      ),
                    ],
                  ),
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      Icon(
                        Icons.power_settings_new,
                        size: 52,
                        color: connected
                            ? const Color(0xFF22C55E)
                            : const Color(0xFFE2574C),
                      ),
                      const SizedBox(height: 6),
                      Text(
                        connected ? 'Connected' : 'Disconnected',
                        style: const TextStyle(
                          fontSize: 16,
                          fontWeight: FontWeight.w800,
                          color: Color(0xFF1F2937),
                        ),
                      ),
                      const SizedBox(height: 8),
                      Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 10,
                          vertical: 4,
                        ),
                        decoration: BoxDecoration(
                          color: connected
                              ? const Color(0xFF16A34A)
                              : const Color(0xFF1F2937).withValues(alpha: 0.10),
                          borderRadius: BorderRadius.circular(999),
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Icon(
                              connected ? Icons.schedule : Icons.offline_bolt,
                              size: 14,
                              color: connected
                                  ? Colors.white
                                  : const Color(0xFF1F2937),
                            ),
                            const SizedBox(width: 5),
                            Text(
                              connected && state.startedAt != null
                                  ? _fmtClock(state.duration)
                                  : '00:00:00',
                              style: TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.w700,
                                color: connected
                                    ? Colors.white
                                    : const Color(0xFF1F2937),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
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

/// Kartu server aktif: ikon server + nama + protokol · port, dan ping.
class _ServerInfoCard extends StatelessWidget {
  const _ServerInfoCard({
    required this.controller,
    required this.connected,
    this.onOpenServers,
  });

  final VpnController controller;
  final bool connected;
  final VoidCallback? onOpenServers;

  @override
  Widget build(BuildContext context) {
    final server = controller.activeServer;
    final ping = controller.lastPing;
    return GlassCard(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
      onTap: onOpenServers,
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
                    colors: [Color(0xFFE2574C), Color(0xFFC24135)],
                  ),
                ),
                child: const Icon(Icons.dns, color: Colors.white, size: 26),
              ),
              Positioned(
                right: -4,
                bottom: -4,
                child: Container(
                  padding: const EdgeInsets.all(2),
                  decoration: BoxDecoration(
                    color: Colors.white,
                    shape: BoxShape.circle,
                    border: Border.all(
                      color: const Color(0xFF1F2937).withValues(alpha: 0.12),
                    ),
                  ),
                  child: Icon(
                    connected ? Icons.check_circle : Icons.radio_button_off,
                    size: 18,
                    color: connected
                        ? const Color(0xFF22C55E)
                        : const Color(0xFF1F2937).withValues(alpha: 0.3),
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
                    color: const Color(0xFF1F2937).withValues(alpha: 0.6),
                  ),
                ),
                Text(
                  server?.name ?? 'Belum ada server',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 16,
                    fontWeight: FontWeight.w800,
                    color: Color(0xFF1F2937),
                  ),
                ),
                Text(
                  server == null
                      ? 'Ketuk untuk memilih'
                      : '${server.protocol.toUpperCase()} · ${server.port}',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    fontSize: 13,
                    color: const Color(0xFF1F2937).withValues(alpha: 0.6),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 10),
          Container(width: 1, height: 44, color: const Color(0xFF1F2937).withValues(alpha: 0.15)),
          const SizedBox(width: 12),
          // Kartu ping BISA DIKLIK: setiap ketukan mengukur ulang latency
          // ke server aktif dan angka ms di bawah langsung diperbarui.
          // Saat pengukuran berjalan, angka diganti ikon berputar.
          GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap:
                controller.pinging ||
                    controller.state.status !=
                        SingBoxConnectionStatus.connected
                ? null
                : () => controller.pingActive(),
            child: Column(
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
                          : const Color(0xFF1F2937).withValues(alpha: 0.45),
                    ),
                    const SizedBox(width: 6),
                    Text(
                      'Ping',
                      style: TextStyle(
                        fontSize: 12,
                        color: const Color(0xFF1F2937).withValues(alpha: 0.6),
                      ),
                    ),
                    const SizedBox(width: 4),
                    Icon(
                      Icons.refresh,
                      size: 14,
                      color: const Color(0xFF1F2937).withValues(alpha: 0.5),
                    ),
                  ],
                ),
                const SizedBox(height: 2),
                SizedBox(
                  height: 20,
                  child: controller.pinging
                      ? const SizedBox(
                          width: 16,
                          height: 16,
                          child: CircularProgressIndicator(
                            strokeWidth: 2,
                            color: Color(0xFFE8867C),
                          ),
                        )
                      : Text(
                          ping == null
                              ? '-'
                              : ping.success
                              ? formatLatency(ping.ping)
                              : 'Gagal',
                          style: TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.w800,
                            color: ping != null && ping.success
                                ? const Color(0xFF16A34A)
                                : const Color(0xFF1F2937).withValues(alpha: 0.7),
                          ),
                        ),
                ),
              ],
            ),
          ),
          const Icon(Icons.chevron_right,
              color: Color(0xFF1F2937).withValues(alpha: 0.45)),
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
              color: Color(0xFF1F2937),
            ),
          ),
        ],
      ),
    );
  }
}

/// Tombol pill biru besar Connect/Disconnect di bagian bawah beranda.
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
          gradient: const LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [Color(0xFFEE6C5F), Color(0xFFD2473C)],
          ),
          boxShadow: [
            BoxShadow(
              color: const Color(0xFFE2574C).withValues(alpha: 0.45),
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
                  const Icon(Icons.send, size: 20, color: Colors.white),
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
