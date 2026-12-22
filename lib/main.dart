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
        notificationTitle: 'NetModPro',
        notificationContent: 'Terhubung - trafik melewati tunnel',
        notificationIcon: 'ic_vpn',
      ),
    ),
  );

  final controller = VpnController();
  // init() bersifat best-effort; jangan blokir peluncuran aplikasi.
  unawaited(controller.init());

  runApp(NetModProApp(controller: controller));
}

/// Widget utama aplikasi.

class NetModProApp extends StatelessWidget {
  const NetModProApp({super.key, required this.controller});

  final VpnController controller;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'NetModPro',
      debugShowCheckedModeBanner: false,
      theme: _netModProTheme(),
      home: HomeShell(controller: controller),
    );
  }

  /// Tema gaya NetMod: latar terang hangat, kartu putih bersih, aksen
  /// coral/merah khas NetMod (marka "N"), teks tinta gelap.
  static ThemeData _netModProTheme() {
    const accent = Color(0xFFE2574C); // coral NetMod

    final scheme = ColorScheme.fromSeed(
      seedColor: accent,
      brightness: Brightness.light,
    ).copyWith(
      primary: accent,
      surface: const Color(0xFFF6F2F0),
      surfaceContainerLowest: Colors.white,
      surfaceContainerLow: const Color(0xFFFBF7F5),
      surfaceContainer: const Color(0xFFF8F1EE),
      surfaceContainerHigh: const Color(0xFFF3E7E3),
      surfaceContainerHighest: const Color(0xFFEEDBD7),
    );

    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.light,
      colorScheme: scheme,
      scaffoldBackgroundColor: const Color(0xFFF6F2F0),
      appBarTheme: const AppBarTheme(
        backgroundColor: Colors.transparent,
        foregroundColor: Color(0xFF1F2937),
        elevation: 0,
        scrolledUnderElevation: 0,
        surfaceTintColor: Colors.transparent,
        centerTitle: false,
        titleTextStyle: TextStyle(
          color: Color(0xFF1F2937),
          fontSize: 18,
          fontWeight: FontWeight.w700,
        ),
      ),
      cardTheme: CardThemeData(
        color: Colors.white,
        elevation: 0,
        surfaceTintColor: Colors.transparent,
        margin: const EdgeInsets.symmetric(horizontal: 0, vertical: 6),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(
            color: const Color(0xFF1F2937).withValues(alpha: 0.08),
          ),
        ),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: Colors.white,
        surfaceTintColor: Colors.transparent,
        indicatorColor: accent.withValues(alpha: 0.14),
        height: 68,
      ),
      listTileTheme: ListTileThemeData(
        iconColor: const Color(0xFF1F2937).withValues(alpha: 0.75),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
      ),
      dividerTheme: DividerThemeData(
        color: const Color(0xFF1F2937).withValues(alpha: 0.10),
        thickness: 1,
      ),
      snackBarTheme: const SnackBarThemeData(
        behavior: SnackBarBehavior.floating,
        backgroundColor: Color(0xFF1F2937),
        contentTextStyle: TextStyle(color: Colors.white),
      ),
      switchTheme: SwitchThemeData(
        thumbColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected)
              ? Colors.white
              : Colors.white60,
        ),
        trackColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected)
              ? accent
              : Colors.black26,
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
          // Background terang lembut ala NetMod: putih hangat dengan sapuan
          // coral tipis — teks tinta gelap selalu terbaca.
          Positioned.fill(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    const Color(0xFFFDF6F4),
                    const Color(0xFFF9EAE7),
                    const Color(0xFFF6F2F0),
                  ],
                  stops: const [0.0, 0.35, 1.0],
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
