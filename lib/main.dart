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
      theme: _brightGlassTheme(),
      home: _GradientBackground(
        child: HomeShell(controller: controller),
      ),
    );
  }

  /// Tema terang "kaca" — cerah, dengan permukaan transparan yang membiarkan
  /// latar gradien langit–mint terlihat tembus.
  static ThemeData _brightGlassTheme() {
    const seed = Color(0xFF0EA5E9); // biru langit cerah
    final scheme = ColorScheme.fromSeed(
      seedColor: seed,
      brightness: Brightness.light,
    ).copyWith(
      // Permukaan tembus pandang supaya gradien latar terlihat.
      surface: Colors.white.withValues(alpha: 0.55),
      surfaceContainerLowest: Colors.white.withValues(alpha: 0.45),
      surfaceContainerLow: Colors.white.withValues(alpha: 0.50),
      surfaceContainer: Colors.white.withValues(alpha: 0.55),
      surfaceContainerHigh: Colors.white.withValues(alpha: 0.62),
      surfaceContainerHighest: Colors.white.withValues(alpha: 0.70),
    );
    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.light,
      colorScheme: scheme,
      scaffoldBackgroundColor: Colors.transparent,
      appBarTheme: const AppBarTheme(
        backgroundColor: Color(0x8CFFFFFF), // putih 55% — kaca
        foregroundColor: Color(0xFF0B4A6F),
        elevation: 0,
        scrolledUnderElevation: 0,
        surfaceTintColor: Colors.transparent,
      ),
      cardTheme: CardThemeData(
        color: Colors.white.withValues(alpha: 0.65),
        elevation: 0,
        surfaceTintColor: Colors.transparent,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(color: Colors.white.withValues(alpha: 0.85)),
        ),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: Colors.white.withValues(alpha: 0.60),
        surfaceTintColor: Colors.transparent,
        indicatorColor: seed.withValues(alpha: 0.16),
        height: 68,
      ),
      dividerTheme: DividerThemeData(
        color: Colors.white.withValues(alpha: 0.9),
        thickness: 1,
      ),
      snackBarTheme: SnackBarThemeData(
        behavior: SnackBarBehavior.floating,
        backgroundColor: const Color(0xFF0B4A6F),
        contentTextStyle: const TextStyle(color: Colors.white),
      ),
    );
  }
}

/// Latar gradien cerah dengan lingkaran lembut — dasar tema transparan.
class _GradientBackground extends StatelessWidget {
  const _GradientBackground({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      decoration: const BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFFAEE4FF), // biru langit
            Color(0xFFEAF9FF), // putih awan
            Color(0xFFD6FFEC), // hijau mint cerah
          ],
        ),
      ),
      child: Stack(
        children: [
          // Lingkaran dekoratif lembut untuk kesan kaca yang cerah.
          Positioned(
            top: -60,
            right: -40,
            child: _softCircle(220, Colors.white.withValues(alpha: 0.45)),
          ),
          Positioned(
            bottom: 120,
            left: -50,
            child: _softCircle(260, Colors.white.withValues(alpha: 0.35)),
          ),
          Positioned(
            bottom: -70,
            right: -30,
            child: _softCircle(
              200,
              const Color(0xFF9BE7FF).withValues(alpha: 0.30),
            ),
          ),
          child,
        ],
      ),
    );
  }

  Widget _softCircle(double size, Color color) {
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(color: color, shape: BoxShape.circle),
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
