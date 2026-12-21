import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import 'screens/home_screen.dart';
import 'screens/logs_screen.dart';
import 'screens/servers_screen.dart';
import 'screens/settings_screen.dart';
import 'services/vpn_controller.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // Inisialisasi engine sing-box (libbox) SEBELUM aplikasi berjalan.
  // Ikon notifikasi 'ic_vpn' berada di android/app/src/main/res/drawable/.
  await SingBox.instance.initialize(
    const SingBoxOptions(
      android: SingBoxAndroidOptions(
        notificationTitle: 'Xray Tunnel',
        notificationContent: 'Terhubung - trafik melewati tunnel',
        notificationIcon: 'ic_vpn',
      ),
    ),
  );

  final controller = VpnController();
  // init() bersifat best-effort; jangan blokir peluncuran aplikasi.
  unawaited(controller.init());

  runApp(XrayTunnelApp(controller: controller));
}

/// Widget utama aplikasi.

class XrayTunnelApp extends StatelessWidget {
  const XrayTunnelApp({super.key, required this.controller});

  final VpnController controller;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Xray Tunnel',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        useMaterial3: true,
        brightness: Brightness.dark,
        colorScheme: ColorScheme.fromSeed(
          seedColor: const Color(0xFF3DDC84),
          brightness: Brightness.dark,
        ),
      ),
      home: HomeShell(controller: controller),
    );
  }
}

/// Shell dengan navigasi bawah 4 tab: Beranda, Server, Log, Setelan.
class HomeShell extends StatefulWidget {
  const HomeShell({super.key, required this.controller});

  final VpnController controller;

  @override
  State<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<HomeShell> {
  int _index = 0;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: IndexedStack(
        index: _index,
        children: [
          HomeScreen(controller: widget.controller),
          ServersScreen(controller: widget.controller),
          LogsScreen(controller: widget.controller),
          SettingsScreen(controller: widget.controller),
        ],
      ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _index,
        onDestinationSelected: (i) => setState(() => _index = i),
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.shield_outlined),
            selectedIcon: Icon(Icons.shield),
            label: 'Beranda',
          ),
          NavigationDestination(
            icon: Icon(Icons.dns_outlined),
            selectedIcon: Icon(Icons.dns),
            label: 'Server',
          ),
          NavigationDestination(
            icon: Icon(Icons.terminal_outlined),
            selectedIcon: Icon(Icons.terminal),
            label: 'Log',
          ),
          NavigationDestination(
            icon: Icon(Icons.settings_outlined),
            selectedIcon: Icon(Icons.settings),
            label: 'Setelan',
          ),
        ],
      ),
    );
  }
}
