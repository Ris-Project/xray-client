import 'package:flutter_test/flutter_test.dart';
import 'package:sing_box/sing_box.dart';

import 'package:xray_client_starter/services/vpn_controller.dart';

void main() {
  group('sinkronisasi server admin (ganti total)', () {
    test('identitas share link sama dengan identitas profil hasil import', () {
      const link =
          'vless://uuid@bakrie.ac.id:443?encryption=none&type=ws'
          '&host=cf.example.io&path=%2Fx&security=tls#Server%20Testing2';
      expect(
        VpnController.linkIdentity(link),
        'Server Testing2|bakrie.ac.id|443',
      );

      const config = SingBoxServerConfig(
        id: 'a',
        name: 'Server Testing2',
        config: '{}',
        protocol: 'vless',
        server: 'bakrie.ac.id',
        port: 443,
      );
      expect(
        VpnController.configIdentity(config),
        VpnController.linkIdentity(link),
      );
    });

    test('profil lama yang tidak ada di daftar admin terdeteksi stale', () {
      final configs = [
        const SingBoxServerConfig(
          id: 'lama',
          name: 'Server Testing2',
          config: '{}',
          protocol: 'vless',
          server: 'bakrie.ac.id',
          port: 443,
        ),
        const SingBoxServerConfig(
          id: 'baru',
          name: 'Server Baru',
          config: '{}',
          protocol: 'vless',
          server: 'baru.ac.id',
          port: 443,
        ),
      ];
      final remote = VpnController.remoteIdentitiesOf(
        '# komentar diabaikan\n'
        'vless://uuid@baru.ac.id:443?type=ws&security=tls#Server%20Baru\n',
      );
      // Hanya profil "lama" yang harus dihapus otomatis.
      expect(VpnController.staleConfigIds(configs, remote), ['lama']);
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

    test('daftar admin kosong / hanya komentar => tidak ada identitas', () {
      expect(
        VpnController.remoteIdentitiesOf('# kosong\n\n// kosong\n; kosong\n'),
        isEmpty,
      );
    });
  });
}
