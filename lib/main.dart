import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:sing_box/sing_box.dart';

import 'screens/about_screen.dart';
import 'screens/config_screen.dart';
import 'screens/home_screen.dart';
import 'screens/logs_screen.dart';
import 'screens/settings_screen.dart';
import 'services/vpn_controller.dart';

/// Identitas aplikasi (gaya SuryaTunnel).
const String kAppName = 'SuryaTunnel';
const String kAppVersion = '1.1.0';
const String kDeveloper = 'RiswanTSM';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  // Inisialisasi engine sing-box (libbox) SEBELUM aplikasi berjalan.
  // Ikon notifikasi 'ic_vpn' berada di android/app/src/main/res/drawable/.
  await SingBox.instance.initialize(
    const SingBoxOptions(
      android: SingBoxAndroidOptions(
        notificationTitle: kAppName,
        notificationContent: 'Terhubung - trafik melewati tunnel',
        notificationIcon: 'ic_vpn',
      ),
    ),
  );

  final controller = VpnController();
  // init() bersifat best-effort; jangan blokir peluncuran aplikasi.
  unawaited(controller.init());

  runApp(SuryaTunnelApp(controller: controller));
}

/// Widget utama aplikasi.

class SuryaTunnelApp extends StatelessWidget {
  const SuryaTunnelApp({super.key, required this.controller});

  final VpnController controller;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: kAppName,
      debugShowCheckedModeBanner: false,
      theme: _suryaTheme(),
      home: HomeShell(controller: controller),
    );
  }

  /// Tema gelap navy + aksen biru/cyan, gaya aplikasi SuryaTunnel.
  static ThemeData _suryaTheme() {
    const accent = Color(0xFF38BDF8); // cyan terang
    const bg = Color(0xFF0B1220); // navy hitam
    const surface = Color(0xFF121A2B); // kartu

    final scheme = ColorScheme.fromSeed(
      seedColor: accent,
      brightness: Brightness.dark,
    ).copyWith(
      surface: bg,
      surfaceContainerLowest: bg,
      surfaceContainerLow: const Color(0xFF0E1626),
      surfaceContainer: surface,
      surfaceContainerHigh: const Color(0xFF18213A),
      surfaceContainerHighest: const Color(0xFF1F2A47),
    );

    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.dark,
      colorScheme: scheme,
      scaffoldBackgroundColor: bg,
      appBarTheme: const AppBarTheme(
        backgroundColor: bg,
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
        color: surface.withValues(alpha: 0.92),
        elevation: 0,
        surfaceTintColor: Colors.transparent,
        margin: const EdgeInsets.symmetric(horizontal: 0, vertical: 6),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(14),
          side: BorderSide(color: Colors.white.withValues(alpha: 0.10)),
        ),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: bg.withValues(alpha: 0.96),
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
        backgroundColor: surface,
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

/// Halaman-halaman yang bisa dibuka lewat drawer (urutan SuryaTunnel).
enum ShellPage { home, config, logs, settings, about }

/// Shell utama dengan DRAWER menu (hamburger kiri atas), seperti
/// SuryaTunnel: Home, Config, Log, Settings, About.
class HomeShell extends StatefulWidget {
  const HomeShell({super.key, required this.controller});

  final VpnController controller;

  @override
  State<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<HomeShell> {
  ShellPage _page = ShellPage.home;

  /// Warna & judul untuk tiap halaman di drawer.
  static const _titles = <ShellPage, String>{
    ShellPage.home: 'Home',
    ShellPage.config: 'Config',
    ShellPage.logs: 'Log',
    ShellPage.settings: 'Settings',
    ShellPage.about: 'About',
  };

  void _go(ShellPage page) {
    setState(() => _page = page);
    Navigator.of(context).pop(); // tutup drawer
  }

  Widget _body() {
    final controller = widget.controller;
    switch (_page) {
      case ShellPage.home:
        return HomeScreen(
          controller: controller,
          onOpenConfig: () => setState(() => _page = ShellPage.config),
          onOpenLogs: () => setState(() => _page = ShellPage.logs),
        );
      case ShellPage.config:
        return ConfigScreen(controller: controller);
      case ShellPage.logs:
        return LogsScreen(controller: controller);
      case ShellPage.settings:
        return SettingsScreen(controller: controller);
      case ShellPage.about:
        return AboutScreen();
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        leading: Builder(
          builder: (drawerContext) => IconButton(
            tooltip: 'Menu',
            icon: const Icon(Icons.menu, color: Colors.white),
            onPressed: () => Scaffold.of(drawerContext).openDrawer(),
          ),
        ),
        title: Text(_titles[_page]!),
      ),
      drawer: _AppDrawer(page: _page, onGo: _go),
      body: AnimatedSwitcher(
        duration: const Duration(milliseconds: 180),
        child: KeyedSubtree(key: ValueKey(_page), child: _body()),
      ),
    );
  }
}

/// Drawer menu khas SuryaTunnel: logo, daftar halaman, dan footer developer.
class _AppDrawer extends StatelessWidget {
  const _AppDrawer({required this.page, required this.onGo});

  final ShellPage page;
  final void Function(ShellPage) onGo;

  @override
  Widget build(BuildContext context) {
    const accent = Color(0xFF38BDF8);

    Widget item(
      ShellPage target,
      IconData icon,
      String label,
    ) {
      final selected = page == target;
      return Padding(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
        child: Material(
          color: selected ? accent.withValues(alpha: 0.16) : Colors.transparent,
          borderRadius: BorderRadius.circular(12),
          child: InkWell(
            borderRadius: BorderRadius.circular(12),
            onTap: () => onGo(target),
            child: ListTile(
              dense: true,
              leading: Icon(
                icon,
                size: 22,
                color: selected ? accent : Colors.white.withValues(alpha: 0.75),
              ),
              title: Text(
                label,
                style: TextStyle(
                  fontSize: 14.5,
                  fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                  color: selected
                      ? accent
                      : Colors.white.withValues(alpha: 0.85),
                ),
              ),
            ),
          ),
        ),
      );
    }

    return Drawer(
      backgroundColor: const Color(0xFF0D1526),
      child: SafeArea(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // ---------- Header logo ----------
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 18, 18, 8),
              child: Row(
                children: [
                  const _DrawerLogo(),
                  const SizedBox(width: 12),
                  Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: const [
                      Text(
                        kAppName,
                        style: TextStyle(
                          fontSize: 18,
                          fontWeight: FontWeight.w800,
                          color: Colors.white,
                        ),
                      ),
                      SizedBox(height: 2),
                      Text(
                        'SSH / V2Ray / Xray Tunnel',
                        style: TextStyle(
                          fontSize: 11.5,
                          color: Colors.white54,
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
            const Divider(),
            const SizedBox(height: 6),
            item(ShellPage.home, Icons.home_outlined, 'Home'),
            item(ShellPage.config, Icons.dns_outlined, 'Config'),
            item(ShellPage.logs, Icons.terminal_outlined, 'Log'),
            item(ShellPage.settings, Icons.settings_outlined, 'Settings'),
            item(ShellPage.about, Icons.info_outline, 'About'),
            const Spacer(),
            const Divider(),
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 6, 18, 14),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Versi $kAppVersion',
                    style: TextStyle(
                      fontSize: 12,
                      color: Colors.white.withValues(alpha: 0.55),
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    'Developer: $kDeveloper',
                    style: TextStyle(
                      fontSize: 12,
                      color: Colors.white.withValues(alpha: 0.55),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Logo lingkaran gradien biru di header drawer.
class _DrawerLogo extends StatelessWidget {
  const _DrawerLogo();

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 46,
      height: 46,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFF38BDF8), Color(0xFF1D6FE0)],
        ),
        boxShadow: [
          BoxShadow(
            color: const Color(0xFF38BDF8).withValues(alpha: 0.45),
            blurRadius: 18,
            spreadRadius: 1,
          ),
        ],
      ),
      child: const Icon(Icons.bolt_rounded, color: Colors.white, size: 26),
    );
  }
}
