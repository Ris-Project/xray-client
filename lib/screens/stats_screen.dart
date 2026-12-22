import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/format.dart';
import '../services/vpn_controller.dart';
import '../widgets/glass_card.dart';

/// Tab statistik: ringkasan trafik live gaya kartu kaca transparan.
class StatsScreen extends StatelessWidget {
  const StatsScreen({super.key, required this.controller});

  final VpnController controller;

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final state = controller.state;
        final stats = controller.stats;
        final connected = state.status == SingBoxConnectionStatus.connected;

        return SafeArea(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 130),
            children: [
              Row(
                children: [
                  const Icon(Icons.bar_chart, color: Color(0xFFEE6C5F)),
                  const SizedBox(width: 10),
                  const Text(
                    'Statistik',
                    style: TextStyle(
                      fontSize: 20,
                      fontWeight: FontWeight.w800,
                      color: Color(0xFF1F2937),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 16),

              // ---------- Kecepatan live ----------
              Row(
                children: [
                  Expanded(
                    child: GlassCard(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              const Icon(
                                Icons.south,
                                size: 16,
                                color: Color(0xFF22C55E),
                              ),
                              const SizedBox(width: 6),
                              Text(
                                'Download',
                                style: TextStyle(
                                  fontSize: 12,
                                  color: Color(0xFF1F2937).withValues(alpha: 0.7),
                                ),
                              ),
                            ],
                          ),
                          const SizedBox(height: 8),
                          Text(
                            formatSpeed(stats.downloadSpeed),
                            style: const TextStyle(
                              fontSize: 20,
                              fontWeight: FontWeight.w800,
                              color: Color(0xFF1F2937),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: GlassCard(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              const Icon(
                                Icons.north,
                                size: 16,
                                color: Color(0xFFE8867C),
                              ),
                              const SizedBox(width: 6),
                              Text(
                                'Upload',
                                style: TextStyle(
                                  fontSize: 12,
                                  color: Color(0xFF1F2937).withValues(alpha: 0.7),
                                ),
                              ),
                            ],
                          ),
                          const SizedBox(height: 8),
                          Text(
                            formatSpeed(stats.uploadSpeed),
                            style: const TextStyle(
                              fontSize: 20,
                              fontWeight: FontWeight.w800,
                              color: Color(0xFF1F2937),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),

              // ---------- Grid ringkasan ----------
              Row(
                children: [
                  Expanded(
                    child: GlassCard(
                      child: _Stat(
                        icon: Icons.schedule,
                        label: 'Durasi sesi',
                        value: formatDuration(state.duration),
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: GlassCard(
                      child: _Stat(
                        icon: Icons.swap_horiz,
                        label: 'Koneksi aktif',
                        value: '${stats.connectionsIn}',
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              Row(
                children: [
                  Expanded(
                    child: GlassCard(
                      child: _Stat(
                        icon: Icons.download_done,
                        label: 'Total unduh',
                        value: formatBytes(stats.downloadTotal),
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: GlassCard(
                      child: _Stat(
                        icon: Icons.drive_folder_upload,
                        label: 'Total unggah',
                        value: formatBytes(stats.uploadTotal),
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              GlassCard(
                child: _Stat(
                  icon: Icons.memory,
                  label: 'Memori core',
                  value: formatBytes(stats.memory),
                ),
              ),
              const SizedBox(height: 8),
              if (!connected)
                Center(
                  child: Text(
                    'Statistik mengalir saat tunnel tersambung.',
                    style: TextStyle(
                      fontSize: 12,
                      fontStyle: FontStyle.italic,
                      color: Color(0xFF1F2937).withValues(alpha: 0.6),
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

/// Item statistik: ikon + label + nilai.
class _Stat extends StatelessWidget {
  const _Stat({
    required this.icon,
    required this.label,
    required this.value,
  });

  final IconData icon;
  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Icon(icon, size: 18, color: const Color(0xFFEE6C5F)),
        const SizedBox(width: 10),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                label,
                style: TextStyle(
                  fontSize: 12,
                  color: Color(0xFF1F2937).withValues(alpha: 0.7),
                ),
              ),
              Text(
                value,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                  fontSize: 16,
                  fontWeight: FontWeight.w800,
                  color: Color(0xFF1F2937),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
