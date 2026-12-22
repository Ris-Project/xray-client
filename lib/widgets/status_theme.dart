import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

/// Pemetaan status tunnel menjadi (label, ikon, warna) untuk UI.
///
/// Warna sengaja tidak mengikuti colorScheme: hijau = terhubung,
/// amber = proses, abu-abu = terputus (gaya NetMod).
class StatusStyle {
  const StatusStyle({
    required this.label,
    required this.icon,
    required this.color,
  });

  final String label;
  final IconData icon;
  final Color color;
}

/// Kembalikan gaya tampilan untuk [status].
StatusStyle statusTheme(BuildContext context, SingBoxConnectionStatus status) {
  switch (status) {
    case SingBoxConnectionStatus.connected:
      return const StatusStyle(
        label: 'Terhubung',
        icon: Icons.check_circle,
        color: Color(0xFF16A34A),
      );
    case SingBoxConnectionStatus.connecting:
      return const StatusStyle(
        label: 'Menghubungkan...',
        icon: Icons.autorenew,
        color: Color(0xFFD97706),
      );
    case SingBoxConnectionStatus.disconnecting:
      return const StatusStyle(
        label: 'Memutuskan...',
        icon: Icons.autorenew,
        color: Color(0xFFD97706),
      );
    case SingBoxConnectionStatus.disconnected:
      return const StatusStyle(
        label: 'Terputus',
        icon: Icons.cancel,
        color: Color(0xFF6B7280),
      );
  }
}
