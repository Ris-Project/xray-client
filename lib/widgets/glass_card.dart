import 'package:material_ui/material_ui.dart';

/// Kartu putih bersih ala NetMod (di atas latar terang hangat).
/// Nama kelas dipertahankan (GlassCard) agar semua layar tetap kompak.
class GlassCard extends StatelessWidget {
  const GlassCard({
    super.key,
    required this.child,
    this.borderRadius = 20,
    this.padding = const EdgeInsets.all(14),
    this.onTap,
    this.color,
  });

  final Widget child;
  final double borderRadius;
  final EdgeInsetsGeometry padding;
  final VoidCallback? onTap;

  /// Warna permukaan khusus (opsional); default putih bersih.
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(borderRadius);
    return ClipRRect(
      borderRadius: radius,
      child: Material(
        color: color ?? Colors.white,
        elevation: 1,
        shadowColor: const Color(0xFF1F2937).withValues(alpha: 0.10),
        shape: RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(
            color: const Color(0xFF1F2937).withValues(alpha: 0.08),
          ),
        ),
        child: InkWell(
          onTap: onTap,
          customBorder: RoundedRectangleBorder(borderRadius: radius),
          child: Padding(padding: padding, child: child),
        ),
      ),
    );
  }
}
