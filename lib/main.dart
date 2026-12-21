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
      theme: _netModTheme(),
      home: HomeShell(controller: controller),
    );
  }

  /// Tema gelap gaya NetMod: latar near-black, kartu rounded gelap,
  /// aksen merah, teks putih.
  static ThemeData _netModTheme() {
    const background = Color(0xFF0B0B0F);
    const card = Color(0xFF17171C);
    const accent = Color(0xFFE53935); // merah NetMod

    final scheme = ColorScheme.fromSeed(
      seedColor: accent,
      brightness: Brightness.dark,
    ).copyWith(
      surface: background,
      surfaceContainerLowest: const Color(0xFF101014),
      surfaceContainerLow: const Color(0xFF141419),
      surfaceContainer: card,
      surfaceContainerHigh: const Color(0xFF1B1B21),
      surfaceContainerHighest: const Color(0xFF20202A),
    );

    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.dark,
      colorScheme: scheme,
      scaffoldBackgroundColor: background,
      appBarTheme: const AppBarTheme(
        backgroundColor: background,
        foregroundColor: Colors.white,
        elevation: 0,
        scrolledUnderElevation: 0,
        surfaceTintColor: Colors.transparent,
        centerTitle: false,
        titleTextStyle: TextStyle(
          color: Colors.white,
          fontSize: 18,
          fontWeight: FontWeight.w700,
        ),
      ),
      cardTheme: CardThemeData(
        color: card,
        elevation: 0,
        surfaceTintColor: Colors.transparent,
        margin: const EdgeInsets.symmetric(horizontal: 0, vertical: 6),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(color: Colors.white.withValues(alpha: 0.06)),
        ),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: const Color(0xFF101014),
        surfaceTintColor: Colors.transparent,
        indicatorColor: accent.withValues(alpha: 0.22),
        height: 68,
      ),
      listTileTheme: ListTileThemeData(
        iconColor: Colors.white.withValues(alpha: 0.75),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
      ),
      dividerTheme: DividerThemeData(
        color: Colors.white.withValues(alpha: 0.08),
        thickness: 1,
      ),
      snackBarTheme: SnackBarThemeData(
        behavior: SnackBarBehavior.floating,
        backgroundColor: const Color(0xFF1F1F26),
        contentTextStyle: const TextStyle(color: Colors.white),
      ),
      switchTheme: SwitchThemeData(
        thumbColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected)
              ? Colors.white
              : Colors.white54,
        ),
        trackColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected)
              ? accent
              : Colors.white24,
        ),
      ),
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
          HomeScreen(
            controller: widget.controller,
            onOpenServers: () => setState(() => _index = 1),
          ),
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
