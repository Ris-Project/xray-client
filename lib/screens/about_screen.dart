import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/vpn_controller.dart';
import '../widgets/glass_card.dart';
import 'logs_screen.dart';

/// Tab Tentang: identitas aplikasi, info engine, pengaturan, izin Android,
/// dan pintu masuk ke log engine — semuanya di atas kartu kaca transparan.
class AboutScreen extends StatelessWidget {
  const AboutScreen({super.key, required this.controller});

  final VpnController controller;

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: controller,
      builder: (context, _) {
        final scheme = Theme.of(context).colorScheme;
        final s = controller.settings;

        return SafeArea(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 130),
            children: [
              // ---------- Header ----------
              Row(
                children: [
                  Container(
                    padding: const EdgeInsets.all(9),
                    decoration: BoxDecoration(
                      color: const Color(0xFFE2574C).withValues(alpha: 0.18),
                      shape: BoxShape.circle,
                    ),
                    child: const Icon(
                      Icons.shield,
                      color: Color(0xFFEE6C5F),
                      size: 24,
                    ),
                  ),
                  const SizedBox(width: 12),
                  const Text(
                    'Tentang Aplikasi',
                    style: TextStyle(
                      fontSize: 20,
                      fontWeight: FontWeight.w800,
                      color: Color(0xFF1F2937),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 16),

              // ---------- Identitas ----------
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'NetModPro — Xray Tunneling',
                      style: TextStyle(
                        fontSize: 18,
                        fontWeight: FontWeight.w800,
                        color: Color(0xFF1F2937),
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
                    const SizedBox(height: 10),
                    Text(
                      'Client tunneling berbasis sing-box / Xray core. '
                      'Server dikelola otomatis oleh admin.',
                      style: TextStyle(
                        fontSize: 13,
                        color: const Color(0xFF1F2937).withValues(alpha: 0.75),
                      ),
                    ),
                    const SizedBox(height: 10),
                    Row(
                      children: [
                        const Icon(
                          Icons.code,
                          size: 15,
                          color: Color(0xFF1F2937).withValues(alpha: 0.55),
                        ),
                        const SizedBox(width: 6),
                        Text(
                          'Developer: RiswanTSM  •  Versi 1.0.12',
                          style: TextStyle(
                            fontSize: 12,
                            color: const Color(0xFF1F2937).withValues(alpha: 0.7),
                          ),
                        ),
                      ],
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),

              // ---------- Pengaturan ----------
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'Pengaturan',
                      style: TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w800,
                        color: Color(0xFF1F2937),
                      ),
                    ),
                    const SizedBox(height: 4),
                    SwitchListTile(
                      contentPadding: EdgeInsets.zero,
                      secondary: const Icon(
                        Icons.rocket_launch_outlined,
                        color: Color(0xFFEE6C5F),
                      ),
                      title: const Text(
                        'Connect otomatis saat aplikasi dibuka',
                        style: TextStyle(fontSize: 14),
                      ),
                      value: s.autoConnectOnStart,
                      onChanged: (v) => controller.updateSettings(
                        s.copyWith(autoConnectOnStart: v),
                      ),
                    ),
                    SwitchListTile(
                      contentPadding: EdgeInsets.zero,
                      secondary: const Icon(
                        Icons.restart_alt,
                        color: Color(0xFFEE6C5F),
                      ),
                      title: const Text(
                        'Reconnect otomatis',
                        style: TextStyle(fontSize: 14),
                      ),
                      subtitle: Text(
                        'Sambungkan kembali saat koneksi terputus',
                        style: TextStyle(
                          fontSize: 12,
                          color: Color(0xFF1F2937).withValues(alpha: 0.6),
                        ),
                      ),
                      value: s.autoReconnectOnDisconnect,
                      onChanged: (v) => controller.updateSettings(
                        s.copyWith(autoReconnectOnDisconnect: v),
                      ),
                    ),
                    SwitchListTile(
                      contentPadding: EdgeInsets.zero,
                      secondary: const Icon(
                        Icons.system_update_outlined,
                        color: Color(0xFFEE6C5F),
                      ),
                      title: const Text(
                        'Mulai saat perangkat dinyalakan',
                        style: TextStyle(fontSize: 14),
                      ),
                      value: s.startOnBoot,
                      onChanged: (v) => controller.updateSettings(
                        s.copyWith(startOnBoot: v),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),

              // ---------- Izin Android ----------
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'Izin Android',
                      style: TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w800,
                        color: Color(0xFF1F2937),
                      ),
                    ),
                    const SizedBox(height: 4),
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      dense: true,
                      leading: const Icon(
                        Icons.vpn_key_outlined,
                        color: Color(0xFFEE6C5F),
                      ),
                      title: const Text('Izin VPN', style: TextStyle(fontSize: 14)),
                      subtitle: Text(
                        'Tampilkan dialog izin koneksi VPN sistem',
                        style: TextStyle(
                          fontSize: 12,
                          color: Color(0xFF1F2937).withValues(alpha: 0.6),
                        ),
                      ),
                      trailing: const Icon(
                        Icons.chevron_right,
                        color: Color(0xFF9AA4AE),
                      ),
                      onTap: () async {
                        final granted =
                            await SingBox.instance.requestVpnPermission();
                        if (context.mounted) {
                          ScaffoldMessenger.of(context).showSnackBar(
                            SnackBar(
                              content: Text(
                                granted
                                    ? 'Izin VPN diberikan'
                                    : 'Izin VPN belum diberikan',
                              ),
                            ),
                          );
                        }
                      },
                    ),
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      dense: true,
                      leading: const Icon(
                        Icons.notifications_outlined,
                        color: Color(0xFFEE6C5F),
                      ),
                      title: const Text(
                        'Izin notifikasi',
                        style: TextStyle(fontSize: 14),
                      ),
                      subtitle: Text(
                        'Agar status VPN tampil di notifikasi',
                        style: TextStyle(
                          fontSize: 12,
                          color: Color(0xFF1F2937).withValues(alpha: 0.6),
                        ),
                      ),
                      trailing: const Icon(
                        Icons.chevron_right,
                        color: Color(0xFF9AA4AE),
                      ),
                      onTap: () async {
                        final granted = await SingBox.instance
                            .requestNotificationPermission();
                        if (context.mounted) {
                          ScaffoldMessenger.of(context).showSnackBar(
                            SnackBar(
                              content: Text(
                                granted
                                    ? 'Izin notifikasi diberikan'
                                    : 'Izin notifikasi belum diberikan',
                              ),
                            ),
                          );
                        }
                      },
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),

              // ---------- Info engine ----------
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'Info Engine',
                      style: TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w800,
                        color: Color(0xFF1F2937),
                      ),
                    ),
                    const SizedBox(height: 8),
                    Text(
                      'Core: ${SingBox.instance.core.name}',
                      style: TextStyle(
                        fontSize: 13,
                        color: Color(0xFF1F2937).withValues(alpha: 0.8),
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      'sing-box version: '
                      '${SingBox.instance.runtimeInfo?.singBoxVersion ?? "-"}',
                      style: TextStyle(
                        fontSize: 13,
                        color: Color(0xFF1F2937).withValues(alpha: 0.8),
                      ),
                    ),
                    const SizedBox(height: 8),
                    Text(
                      'Mendukung VLESS+Reality, VMess, Trojan, Shadowsocks, '
                      'Hysteria2, TUIC, dan WireGuard.',
                      style: TextStyle(
                        fontSize: 12,
                        color: Color(0xFF1F2937).withValues(alpha: 0.6),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 12),

              // ---------- Log engine ----------
              GlassCard(
                onTap: () {
                  Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => LogsScreen(controller: controller),
                    ),
                  );
                },
                child: Row(
                  children: [
                    const Icon(
                      Icons.terminal,
                      color: Color(0xFFEE6C5F),
                      size: 22,
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const Text(
                            'Log Engine',
                            style: TextStyle(
                              fontSize: 14,
                              fontWeight: FontWeight.w700,
                              color: Color(0xFF1F2937),
                            ),
                          ),
                          Text(
                            'Lihat log live dari core sing-box',
                            style: TextStyle(
                              fontSize: 12,
                              color: Color(0xFF1F2937).withValues(alpha: 0.6),
                            ),
                          ),
                        ],
                      ),
                    ),
                    const Icon(Icons.chevron_right, color: Color(0xFF9AA4AE)),
                  ],
                ),
              ),
              const SizedBox(height: 8),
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
