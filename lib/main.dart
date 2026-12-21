import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import 'screens/home_screen.dart';
import 'screens/servers_screen.dart';
import 'screens/about_screen.dart';
import 'screens/stats_screen.dart';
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

  /// Tema biru "teknologi" gaya Xray Tunneling: latar transparan di atas
  /// background peta dunia, kartu kaca, aksen biru terang.
  static ThemeData _netModTheme() {
    const accent = Color(0xFF2E9BFF); // biru terang
    const deepBlue = Color(0xFF04122B); // navy gelap

    final scheme = ColorScheme.fromSeed(
      seedColor: accent,
      brightness: Brightness.dark,
    ).copyWith(
      surface: deepBlue,
      surfaceContainerLowest: deepBlue,
      surfaceContainerLow: const Color(0xFF0A1E3F),
      surfaceContainer: const Color(0xFF0D2549),
      surfaceContainerHigh: const Color(0xFF123061),
      surfaceContainerHighest: const Color(0xFF173B77),
    );

    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.dark,
      colorScheme: scheme,
      // Scaffold transparan supaya background peta dunia terlihat.
      scaffoldBackgroundColor: Colors.transparent,
      appBarTheme: AppBarTheme(
        backgroundColor: Colors.transparent,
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
        // Kartu semi-transparan biru gelap: teks tetap terbaca di atas peta.
        color: const Color(0xFF071B3D).withValues(alpha: 0.78),
        elevation: 0,
        surfaceTintColor: Colors.transparent,
        margin: const EdgeInsets.symmetric(horizontal: 0, vertical: 6),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(color: Colors.white.withValues(alpha: 0.10)),
        ),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: const Color(0xCC04122B),
        surfaceTintColor: Colors.transparent,
        indicatorColor: accent.withValues(alpha: 0.30),
        height: 68,
      ),
      listTileTheme: ListTileThemeData(
        iconColor: Colors.white.withValues(alpha: 0.8),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
      ),
      dividerTheme: DividerThemeData(
        color: Colors.white.withValues(alpha: 0.12),
        thickness: 1,
      ),
      snackBarTheme: SnackBarThemeData(
        behavior: SnackBarBehavior.floating,
        backgroundColor: const Color(0xFF0A1E3F),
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

/// Shell dengan navigasi bawah 4 tab: Home, Server, Stats, About.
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
      extendBody: true,
      body: Stack(
        children: [
          // Background peta dunia transparan (muncul di semua tab).
          Positioned.fill(
            child: Image.asset(
              'assets/images/world_bg.png',
              fit: BoxFit.cover,
              alignment: Alignment.topCenter,
            ),
          ),
          // Overlay gelap ke bawah agar teks tetap terbaca.
          Positioned.fill(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    Colors.transparent,
                    const Color(0xFF04122B).withValues(alpha: 0.45),
                    const Color(0xFF04122B).withValues(alpha: 0.82),
                  ],
                  stops: const [0.0, 0.42, 1.0],
                ),
              ),
            ),
          ),
          IndexedStack(
            index: _index,
            children: [
              HomeScreen(
                controller: widget.controller,
                onOpenServers: () => setState(() => _index = 1),
              ),
              ServersScreen(controller: widget.controller),
              StatsScreen(controller: widget.controller),
              AboutScreen(controller: widget.controller),
            ],
          ),
        ],
      ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _index,
        onDestinationSelected: (i) => setState(() => _index = i),
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.home_outlined),
            selectedIcon: Icon(Icons.home),
            label: 'Home',
          ),
          NavigationDestination(
            icon: Icon(Icons.dns_outlined),
            selectedIcon: Icon(Icons.dns),
            label: 'Server',
          ),
          NavigationDestination(
            icon: Icon(Icons.bar_chart_outlined),
            selectedIcon: Icon(Icons.bar_chart),
            label: 'Stats',
          ),
          NavigationDestination(
            icon: Icon(Icons.info_outline),
            selectedIcon: Icon(Icons.info),
            label: 'About',
          ),
        ],
      ),
    );
  }
}
