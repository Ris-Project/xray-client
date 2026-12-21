import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/vpn_controller.dart';

/// Tab pengaturan: toggle perilaku persisten plugin dan izin Android.
class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, required this.controller});

  final VpnController controller;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Scaffold(
      appBar: AppBar(title: const Text('Setelan')),
      body: ListenableBuilder(
        listenable: controller,
        builder: (context, _) {
          final s = controller.settings;
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              // ---------- Perilaku koneksi ----------
              Text('Koneksi', style: Theme.of(context).textTheme.titleSmall),
              const SizedBox(height: 8),
              SwitchListTile(
                secondary: const Icon(Icons.rocket_launch_outlined),
                title: const Text('Sambungkan otomatis saat aplikasi dibuka'),
                subtitle: const Text('Engine langsung connect ke server aktif'),
                value: s.autoConnectOnStart,
                onChanged: (v) => controller.updateSettings(
                  s.copyWith(autoConnectOnStart: v),
                ),
              ),
              SwitchListTile(
                secondary: const Icon(Icons.restart_alt),
                title: const Text('Reconnect otomatis'),
                subtitle: const Text(
                  'Sambungkan kembali saat koneksi terputus',
                ),
                value: s.autoReconnectOnDisconnect,
                onChanged: (v) => controller.updateSettings(
                  s.copyWith(autoReconnectOnDisconnect: v),
                ),
              ),
              SwitchListTile(
                secondary: const Icon(Icons.lock_outline),
                title: const Text('Kill switch'),
                subtitle: const Text(
                  'Blokir trafik internet saat VPN tidak aktif',
                ),
                value: s.killSwitch,
                onChanged: (v) =>
                    controller.updateSettings(s.copyWith(killSwitch: v)),
              ),
              SwitchListTile(
                secondary: const Icon(Icons.system_update_outlined),
                title: const Text('Mulai saat perangkat dinyalakan'),
                subtitle: const Text(
                  'Start on boot (butuh izin VPN yang sudah diberikan)',
                ),
                value: s.startOnBoot,
                onChanged: (v) =>
                    controller.updateSettings(s.copyWith(startOnBoot: v)),
              ),
              const SizedBox(height: 24),

              // ---------- Izin Android ----------
              Text(
                'Izin Android',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              const SizedBox(height: 8),
              ListTile(
                leading: const Icon(Icons.vpn_key_outlined),
                title: const Text('Izin VPN'),
                subtitle: const Text(
                  'Tampilkan dialog izin koneksi VPN sistem',
                ),
                trailing: const Icon(Icons.chevron_right),
                onTap: () async {
                  final granted = await SingBox.instance.requestVpnPermission();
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
                leading: const Icon(Icons.notifications_outlined),
                title: const Text('Izin notifikasi'),
                subtitle: const Text(
                  'Dibutuhkan agar status VPN tampil di notifikasi',
                ),
                trailing: const Icon(Icons.chevron_right),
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
              const SizedBox(height: 24),

              // ---------- Info engine ----------
              Text(
                'Info Engine',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              const SizedBox(height: 8),
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  color: scheme.surfaceContainerHigh,
                  borderRadius: BorderRadius.circular(16),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('Core: ${SingBox.instance.core.name}'),
                    const SizedBox(height: 4),
                    Text(
                      'sing-box version: '
                      '${SingBox.instance.runtimeInfo?.singBoxVersion ?? "-"}',
                    ),
                    const SizedBox(height: 4),
                    const Text(
                      'Mendukung VLESS+Reality, VMess, Trojan, Shadowsocks, '
                      'Hysteria2, TUIC, dan WireGuard.',
                      style: TextStyle(fontSize: 12),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 24),

              // ---------- Tentang aplikasi ----------
              Text(
                'Tentang Aplikasi',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              const SizedBox(height: 8),
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  color: scheme.surfaceContainerHigh,
                  borderRadius: BorderRadius.circular(16),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Icon(
                          Icons.shield_outlined,
                          size: 18,
                          color: scheme.primary,
                        ),
                        const SizedBox(width: 8),
                        const Text(
                          'Xray Tunnel',
                          style: TextStyle(
                            fontSize: 16,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 4),
                    Text(
                      'Client tunneling berbasis sing-box / Xray core.',
                      style: TextStyle(
                        color: scheme.onSurfaceVariant,
                        fontSize: 13,
                      ),
                    ),
                    const SizedBox(height: 12),
                    Row(
                      children: [
                        Icon(
                          Icons.code,
                          size: 16,
                          color: scheme.onSurfaceVariant,
                        ),
                        const SizedBox(width: 8),
                        const Text('Developer: '),
                        Text(
                          'RiswanTSM',
                          style: TextStyle(
                            fontWeight: FontWeight.w600,
                            color: scheme.primary,
                          ),
                        ),
                      ],
                    ),
                  ],
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}
