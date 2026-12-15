import 'package:material_ui/material_ui.dart';

/// RideBooking design system.
/// Deep "ink" navy base, warm paper surfaces, and one Admin-approved accent colour.
enum Accent { teal, indigo, coral, amber, emerald }

extension AccentX on Accent {
  /// Name used by the backend (users.accent_color).
  String get apiName => name.toUpperCase();

  Color get color => switch (this) {
        Accent.teal => const Color(0xFF0E9F9A),
        Accent.indigo => const Color(0xFF4F46E5),
        Accent.coral => const Color(0xFFEF5B4C),
        Accent.amber => const Color(0xFFE59A12),
        Accent.emerald => const Color(0xFF0F9F6E),
      };

  static Accent fromApi(String? v) =>
      Accent.values.firstWhere((a) => a.apiName == (v ?? '').toUpperCase(), orElse: () => Accent.teal);
}

class RbColors {
  static const ink = Color(0xFF0E1A2B);
  static const inkSoft = Color(0xFF26354A);
  static const paper = Color(0xFFF6F5F1);
  static const paperDark = Color(0xFF0A111C);
  static const cardDark = Color(0xFF131D2B);
  static const success = Color(0xFF1E9E5A);
  static const warning = Color(0xFFD98A0B);
  static const danger = Color(0xFFD64545);
  static const info = Color(0xFF2F6FD6);

  // Seat map colours (also explained in the legend, so colour is never the only signal).
  static const seatAvailable = Color(0xFFFFFFFF);
  static const seatBooked = Color(0xFFB8BFC9);
  static const seatLocked = Color(0xFFF3D28B);
  static const seatLadies = Color(0xFFF7C9D7);
}

/// Soft layered shadows (cards float a little above the warm paper background).
class RbShadow {
  static List<BoxShadow> card(BuildContext context) => Theme.of(context).brightness == Brightness.dark
      ? const []
      : const [
          BoxShadow(color: Color(0x0F0E1A2B), blurRadius: 18, offset: Offset(0, 6)),
          BoxShadow(color: Color(0x0A0E1A2B), blurRadius: 3, offset: Offset(0, 1)),
        ];
  static const List<BoxShadow> raised = [
    BoxShadow(color: Color(0x220E1A2B), blurRadius: 28, offset: Offset(0, 12)),
  ];
}

/// Brand colours for the three services (used for icons, chips and hero tiles in light and dark).
class RbService {
  static const local = Color(0xFFE08A1E); // LocalRide: saffron
  static const bus = Color(0xFF2F5BD3); // BookTheBus: royal blue
  static const friendly = Color(0xFF14A37F); // FriendlyRide: green
}

class RbSpace {
  static const xs = 4.0;
  static const sm = 8.0;
  static const md = 16.0;
  static const lg = 24.0;
  static const xl = 32.0;
  static const radius = 18.0;
}

ThemeData buildTheme(Brightness brightness, Accent accent) {
  final dark = brightness == Brightness.dark;
  final scheme = ColorScheme.fromSeed(
    seedColor: accent.color,
    brightness: brightness,
    primary: accent.color,
    surface: dark ? RbColors.paperDark : RbColors.paper,
  ).copyWith(
    secondary: dark ? const Color(0xFFCBD5E1) : RbColors.ink,
    error: RbColors.danger,
  );
  final base = ThemeData(useMaterial3: true, colorScheme: scheme, brightness: brightness);
  final text = base.textTheme.apply(
    bodyColor: dark ? const Color(0xFFE6EAF0) : RbColors.ink,
    displayColor: dark ? Colors.white : RbColors.ink,
  );
  final shape = RoundedRectangleBorder(borderRadius: BorderRadius.circular(RbSpace.radius));
  return base.copyWith(
    scaffoldBackgroundColor: scheme.surface,
    textTheme: text.copyWith(
      headlineMedium: text.headlineMedium?.copyWith(fontWeight: FontWeight.w800, letterSpacing: -0.5),
      titleLarge: text.titleLarge?.copyWith(fontWeight: FontWeight.w700, letterSpacing: -0.2),
      titleMedium: text.titleMedium?.copyWith(fontWeight: FontWeight.w700),
    ),
    appBarTheme: AppBarTheme(
      backgroundColor: scheme.surface,
      foregroundColor: dark ? Colors.white : RbColors.ink,
      elevation: 0,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleTextStyle: text.titleLarge,
    ),
    cardTheme: CardThemeData(
      color: dark ? RbColors.cardDark : Colors.white,
      elevation: 0,
      shape: shape.copyWith(
        side: BorderSide(color: dark ? const Color(0xFF223047) : const Color(0xFFE7E4DC)),
      ),
      margin: EdgeInsets.zero,
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: dark ? const Color(0xFF162234) : Colors.white,
      border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide.none),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(14),
        borderSide: BorderSide(color: dark ? const Color(0xFF26354A) : const Color(0xFFE3E0D7)),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(14),
        borderSide: BorderSide(color: accent.color, width: 2),
      ),
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 16),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        minimumSize: const Size(64, 54),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
        textStyle: const TextStyle(fontWeight: FontWeight.w700, fontSize: 16),
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        minimumSize: const Size(64, 50),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
      ),
    ),
    chipTheme: base.chipTheme.copyWith(shape: const StadiumBorder()),
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: dark ? RbColors.cardDark : Colors.white,
      indicatorColor: accent.color.withValues(alpha: 0.16),
      height: 68,
    ),
    snackBarTheme: const SnackBarThemeData(behavior: SnackBarBehavior.floating),
  );
}
