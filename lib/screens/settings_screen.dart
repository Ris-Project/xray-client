import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import '../services/vpn_controller.dart';

/// Halaman Settings gaya SuryaTunnel: koneksi otomatis, reconnect,
/// start on boot, kill switch, quick settings tile, izin Android,
/// dan info tuning (DNS / IPv4 / QUIC).
class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, required this.controller});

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
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 24),
            children: [
              // ---------- Koneksi ----------
              _SectionCard(
                title: 'Koneksi',
                children: [
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    secondary: const Icon(
                      Icons.rocket_launch_outlined,
                      color: Color(0xFF38BDF8),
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
                      color: Color(0xFF38BDF8),
                    ),
                    title: const Text(
                      'Reconnect otomatis',
                      style: TextStyle(fontSize: 14),
                    ),
                    subtitle: Text(
                      'Sambungkan kembali saat koneksi terputus',
                      style: TextStyle(
                        fontSize: 12,
                        color: Colors.white.withValues(alpha: 0.6),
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
                      color: Color(0xFF38BDF8),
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
              const SizedBox(height: 12),

              // ---------- Keamanan ----------
              _SectionCard(
                title: 'Keamanan',
                children: [
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    secondary: const Icon(
                      Icons.gpp_bad_outlined,
                      color: Color(0xFF38BDF8),
                    ),
                    title: const Text(
                      'Kill switch',
                      style: TextStyle(fontSize: 14),
                    ),
                    subtitle: Text(
                      'Blokir internet saat tunnel terputus',
                      style: TextStyle(
                        fontSize: 12,
                        color: Colors.white.withValues(alpha: 0.6),
                      ),
                    ),
                    value: s.killSwitch,
                    onChanged: (v) => controller.updateSettings(
                      s.copyWith(killSwitch: v),
                    ),
                  ),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    secondary: const Icon(
                      Icons.grid_view_rounded,
                      color: Color(0xFF38BDF8),
                    ),
                    title: const Text(
                      'Tile di Quick Settings',
                      style: TextStyle(fontSize: 14),
                    ),
                    subtitle: Text(
                      'Tombol VPN di panel notifikasi Android',
                      style: TextStyle(
                        fontSize: 12,
                        color: Colors.white.withValues(alpha: 0.6),
                      ),
                    ),
                    value: s.quickSettingsTile,
                    onChanged: (v) => controller.updateSettings(
                      s.copyWith(quickSettingsTile: v),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),

              // ---------- Izin Android ----------
              _SectionCard(
                title: 'Izin Android',
                children: [
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    dense: true,
                    leading: const Icon(
                      Icons.vpn_key_outlined,
                      color: Color(0xFF38BDF8),
                    ),
                    title: const Text(
                      'Izin VPN',
                      style: TextStyle(fontSize: 14),
                    ),
                    subtitle: Text(
                      'Tampilkan dialog izin koneksi VPN sistem',
                      style: TextStyle(
                        fontSize: 12,
                        color: Colors.white.withValues(alpha: 0.6),
                      ),
                    ),
                    trailing: const Icon(
                      Icons.chevron_right,
                      color: Colors.white54,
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
                      color: Color(0xFF38BDF8),
                    ),
                    title: const Text(
                      'Izin notifikasi',
                      style: TextStyle(fontSize: 14),
                    ),
                    subtitle: Text(
                      'Agar status VPN tampil di notifikasi',
                      style: TextStyle(
                        fontSize: 12,
                        color: Colors.white.withValues(alpha: 0.6),
                      ),
                    ),
                    trailing: const Icon(
                      Icons.chevron_right,
                      color: Colors.white54,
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
              const SizedBox(height: 12),

              // ---------- Info tuning ----------
              _SectionCard(
                title: 'Optimasi Koneksi',
                children: [
                  _InfoRow(icon: Icons.dns, text: 'DNS: 1.1.1.1 / 1.0.0.1 (Cloudflare)'),
                  _InfoRow(icon: Icons.lan_outlined, text: 'Paksa IPv4 — trafik IPv6 ditolak langsung'),
                  _InfoRow(icon: Icons.block, text: 'QUIC (UDP 443) diblokir agar streaming stabil'),
                ],
              ),
              const SizedBox(height: 8),
              Center(
                child: Text(
                  'Pengaturan tersimpan otomatis di perangkat',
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

/// Kartu bagian dengan judul + konten switch/list.
class _SectionCard extends StatelessWidget {
  const _SectionCard({required this.title, required this.children});

  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Card(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(14, 12, 14, 8),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              title,
              style: const TextStyle(
                fontSize: 15,
                fontWeight: FontWeight.w800,
                color: Colors.white,
              ),
            ),
            const SizedBox(height: 4),
            ...children,
          ],
        ),
      ),
    );
  }
}

/// Baris info statis (ikon + teks) di kartu Optimasi Koneksi.
class _InfoRow extends StatelessWidget {
  const _InfoRow({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        children: [
          Icon(icon, size: 18, color: Colors.white54),
          const SizedBox(width: 12),
          Expanded(
            child: Text(
              text,
              style: TextStyle(
                fontSize: 13,
                color: Colors.white.withValues(alpha: 0.8),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
