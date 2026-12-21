import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

/// Pemetaan status tunnel menjadi (label, ikon, warna) untuk UI.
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
  final scheme = Theme.of(context).colorScheme;
  switch (status) {
    case SingBoxConnectionStatus.connected:
      return StatusStyle(
        label: 'Tersambung',
        icon: Icons.check_circle,
        color: scheme.primary,
      );
    case SingBoxConnectionStatus.connecting:
      return StatusStyle(
        label: 'Menghubungkan...',
        icon: Icons.autorenew,
        color: scheme.tertiary,
      );
    case SingBoxConnectionStatus.disconnecting:
      return StatusStyle(
        label: 'Memutuskan...',
        icon: Icons.autorenew,
        color: scheme.tertiary,
      );
    case SingBoxConnectionStatus.disconnected:
      return StatusStyle(
        label: 'Terputus',
        icon: Icons.cancel,
        color: scheme.onSurfaceVariant,
      );
  }
}
