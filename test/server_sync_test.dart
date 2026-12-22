import 'package:flutter_test/flutter_test.dart';
import 'package:sing_box/sing_box.dart';

import 'package:xray_client_starter/services/vpn_controller.dart';

void main() {
  const linkUuid1 =
      'vless://11111111-1111-1111-1111-111111111111@bakrie.ac.id:443'
      '?encryption=none&type=ws&host=cf.example.io&path=%2Fx-1'
      '&security=tls#Server%20Testing2';
  const linkUuid2 =
      'vless://22222222-2222-2222-2222-222222222222@bakrie.ac.id:443'
      '?encryption=none&type=ws&host=cf.example.io&path=%2Fx-2'
      '&security=tls#Server%20Testing2';

  group('sidik jari link (deteksi perubahan isi server)', () {
    test('link yang sama menghasilkan sidik jari yang sama', () {
      expect(VpnController.linkFingerprint(linkUuid1),
          VpnController.linkFingerprint(linkUuid1));
    });

    test('ganti NAMA saja tidak mengubah sidik jari', () {
      final renamed = linkUuid1.replaceFirst('Server%20Testing2', 'Server%20Ajaib');
      expect(VpnController.linkFingerprint(renamed),
          VpnController.linkFingerprint(linkUuid1));
    });

    test('ganti UUID dengan nama sama TERDETEKSI sebagai server berbeda', () {
      final fp1 = VpnController.linkFingerprint(linkUuid1);
      final fp2 = VpnController.linkFingerprint(linkUuid2);
      expect(fp1, isNotNull);
      expect(fp2, isNotNull);
      expect(fp1 == fp2, isFalse);
    });

    test('ganti path dengan nama sama TERDETEKSI', () {
      final otherPath = linkUuid1.replaceFirst('%2Fx-1', '%2Fy-9');
      expect(VpnController.linkFingerprint(otherPath),
          isNot(VpnController.linkFingerprint(linkUuid1)));
    });

    test('profil tersimpan dibandingkan dengan link admin lewat sidik jari',
        () {
      final outbound = SingBoxShareLink.parse(linkUuid1);
      final config = SingBoxServerConfig.fromOutbound(
        outbound.json,
        id: outbound.tag,
        name: outbound.name ?? outbound.tag,
        link: outbound.link,
      );
      expect(
        VpnController.configFingerprint(config),
        VpnController.linkFingerprint(linkUuid1),
      );
    });

    test('urutan sidik jari mengikuti daftar admin, duplikat dibuang', () {
      final fps = VpnController.remoteFingerprintsOf(
        '$linkUuid1\n$linkUuid2\n$linkUuid1\n',
      );
      expect(fps.length, 2);
      expect(fps.first, VpnController.linkFingerprint(linkUuid1));
      expect(fps.last, VpnController.linkFingerprint(linkUuid2));
    });

    test('daftar admin kosong / hanya komentar => tidak ada sidik jari', () {
      expect(
        VpnController.remoteFingerprintsOf('# kosong\n\n// kosong\n; kosong\n'),
        isEmpty,
      );
    });
  });

  group('identitas legacy (adopsi profil versi lama)', () {
    test('identitas share link sama dengan identitas profil hasil import', () {
      final outbound = SingBoxShareLink.parse(linkUuid1);
      final config = SingBoxServerConfig.fromOutbound(
        outbound.json,
        id: outbound.tag,
        name: outbound.name ?? outbound.tag,
        link: outbound.link,
      );
      expect(
        VpnController.configIdentity(config),
        'Server Testing2|bakrie.ac.id|443',
      );
    });

    test('urutan identitas mengikuti daftar admin, duplikat dibuang', () {
      final remote = VpnController.remoteIdentitiesOf(
        'vless://u@a.com:443#A\n'
        'vless://u@b.com:443#B\n'
        'vless://u@a.com:443#A\n',
      );
      expect(remote.toList(), ['A|a.com|443', 'B|b.com|443']);
    });

    test('link tanpa nama maupun port tetap terdeteksi (port default 443)', () {
      final remote = VpnController.remoteIdentitiesOf('vless://u@c.com\n');
      expect(remote, {'|c.com|443'});
    });
  });

  group('profil yang dihapus otomatis saat sinkronisasi', () {
    SingBoxServerConfig configFrom(String link, {String? subscriptionId}) {
      final outbound = SingBoxShareLink.parse(link);
      return SingBoxServerConfig.fromOutbound(
        outbound.json,
        id: outbound.tag,
        name: outbound.name ?? outbound.tag,
        link: outbound.link,
        subscriptionId: subscriptionId,
      );
    }

    final fps1 = VpnController.linkFingerprint(linkUuid1)!;
    final fps2 = VpnController.linkFingerprint(linkUuid2)!;
    final legacyUuid1 = 'Server Testing2|bakrie.ac.id|443';

    test('profil admin yang hilang dari daftar terbaru dihapus', () {
      final configs = [configFrom(linkUuid2, subscriptionId: 'admin')];
      expect(
        VpnController.staleAdminConfigIds(
          configs,
          remoteFingerprints: {fps1},
          remoteLegacyIdentities: {legacyUuid1},
        ),
        ['Server Testing2'],
      );
    });

    test('profil admin yang masih ada di daftar terbaru dipertahankan', () {
      final configs = [configFrom(linkUuid1, subscriptionId: 'admin')];
      expect(
        VpnController.staleAdminConfigIds(
          configs,
          remoteFingerprints: {fps1},
          remoteLegacyIdentities: {legacyUuid1},
        ),
        isEmpty,
      );
    });

    test(
        'profil legacy versi lama dengan isi lama (admin rotasi UUID pada '
        'link bernama sama) ikut dihapus supaya diganti profil baru', () {
      final configs = [configFrom(linkUuid1)]; // tanpa tag (versi lama)
      expect(
        VpnController.staleAdminConfigIds(
          configs,
          remoteFingerprints: {fps2}, // admin kini mengirim UUID baru
          remoteLegacyIdentities: {legacyUuid1},
        ),
        ['Server Testing2'],
      );
    });

    test('profil yang tidak berhubungan dengan admin TIDAK dihapus', () {
      const milikPengguna =
          'vless://33333333-3333-3333-3333-333333333333@pribadi.com:8443'
          '?type=ws&security=tls#Server%20Pribadi';
      final configs = [configFrom(milikPengguna)];
      expect(
        VpnController.staleAdminConfigIds(
          configs,
          remoteFingerprints: {fps2},
          remoteLegacyIdentities: {legacyUuid1},
        ),
        isEmpty,
      );
    });
  });
}
