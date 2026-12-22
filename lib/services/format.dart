/// Helper format angka untuk tampilan UI (kecepatan, durasi, latency).
library;

/// Format ukuran byte menjadi string mudah dibaca.
///
/// Contoh: 512 -> "512 B", 1536 -> "1.5 KB", 1048576 -> "1.0 MB".
String formatBytes(int bytes) {
  if (bytes < 0) return '-';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  var value = bytes.toDouble();
  var unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit++;
  }
  if (unit == 0) return '${value.round()} ${units[unit]}';
  return '${value.toStringAsFixed(value >= 100 ? 0 : 1)} ${units[unit]}';
}

/// Format kecepatan byte/detik, contoh: "1.2 MB/s".
String formatSpeed(int bytesPerSecond) {
  if (bytesPerSecond <= 0) return '0 B/s';
  return '${formatBytes(bytesPerSecond)}/s';
}

/// Format durasi menjadi "1j 2m 3d", "5m 12d" atau "42d".
String formatDuration(Duration d) {
  final h = d.inHours;
  final m = d.inMinutes % 60;
  final s = d.inSeconds % 60;
  if (h > 0) return '${h}j ${m}m ${s}d';
  if (m > 0) return '${m}m ${s}d';
  return '${s}d';
}

/// Format latency menjadi "123 ms" atau "-" jika belum ada hasil.
String formatLatency(int? pingMs) {
  if (pingMs == null || pingMs <= 0) return '-';
  return '$pingMs ms';
}
