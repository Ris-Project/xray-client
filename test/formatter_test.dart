import 'package:flutter_test/flutter_test.dart';

import 'package:xray_client_starter/services/format.dart';

void main() {
  group('formatBytes', () {
    test('format byte kecil', () {
      expect(formatBytes(0), '0 B');
      expect(formatBytes(512), '512 B');
    });

    test('format KB dan MB', () {
      expect(formatBytes(1536), '1.5 KB');
      expect(formatBytes(1048576), '1.0 MB');
      expect(formatBytes(5 * 1024 * 1024), '5.0 MB');
    });

    test('format GB', () {
      expect(formatBytes(3 * 1024 * 1024 * 1024), '3.0 GB');
    });

    test('nilai negatif menghasilkan strip', () {
      expect(formatBytes(-1), '-');
    });
  });

  group('formatSpeed', () {
    test('kecepatan nol', () {
      expect(formatSpeed(0), '0 B/s');
    });

    test('kecepatan positif', () {
      expect(formatSpeed(2048), '2.0 KB/s');
    });
  });

  group('formatDuration', () {
    test('hanya detik', () {
      expect(formatDuration(const Duration(seconds: 42)), '42d');
    });

    test('menit dan detik', () {
      expect(formatDuration(const Duration(minutes: 5, seconds: 12)), '5m 12d');
    });

    test('jam menit detik', () {
      expect(
        formatDuration(const Duration(hours: 1, minutes: 2, seconds: 3)),
        '1j 2m 3d',
      );
    });
  });

  group('formatLatency', () {
    test('nilai null', () {
      expect(formatLatency(null), '-');
    });

    test('nilai valid', () {
      expect(formatLatency(123), '123 ms');
    });
  });
}
