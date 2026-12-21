import 'dart:ui';

import 'package:material_ui/material_ui.dart';

/// Kartu kaca transparan (backdrop blur) yang dipakai di atas background
/// peta dunia — memberi efek "transparan" seperti aplikasi VPN premium.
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

  /// Warna permukaan khusus (opsional); default putih transparan.
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(borderRadius);
    return ClipRRect(
      borderRadius: radius,
      child: BackdropFilter(
        filter: ImageFilter.blur(sigmaX: 14, sigmaY: 14),
        child: Material(
          color: color ?? Colors.white.withValues(alpha: 0.08),
          shape: RoundedRectangleBorder(
            borderRadius: radius,
            side: BorderSide(color: Colors.white.withValues(alpha: 0.16)),
          ),
          child: InkWell(
            onTap: onTap,
            customBorder: RoundedRectangleBorder(borderRadius: radius),
            child: Padding(padding: padding, child: child),
          ),
        ),
      ),
    );
  }
}
