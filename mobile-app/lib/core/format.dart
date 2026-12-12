import 'package:intl/intl.dart';

/// Formatting helpers (money in rupees, dates, durations).
class Fmt {
  static String money(num? v) {
    final f = NumberFormat.currency(locale: 'en_IN', symbol: '₹', decimalDigits: (v ?? 0) % 1 == 0 ? 0 : 2);
    return f.format(v ?? 0);
  }

  static String date(DateTime? d) => d == null ? '-' : DateFormat('d MMM yyyy').format(d);
  static String time(DateTime? d) => d == null ? '-' : DateFormat('HH:mm').format(d);
  static String dateTime(DateTime? d) => d == null ? '-' : DateFormat('d MMM, HH:mm').format(d);
  static String apiDate(DateTime d) => DateFormat('yyyy-MM-dd').format(d);

  static String duration(int minutes) {
    if (minutes <= 0) return '-';
    final h = minutes ~/ 60;
    final m = minutes % 60;
    if (h == 0) return '${m}m';
    return m == 0 ? '${h}h' : '${h}h ${m}m';
  }

  /// Masks a phone number: 98******10.
  static String maskPhone(String p) => p.length < 4 ? p : '${p.substring(0, 2)}******${p.substring(p.length - 2)}';

  /// Indian 10-digit mobile number starting 6-9 (same rule as the backend).
  static bool validPhone(String p) => RegExp(r'^[6-9][0-9]{9}$').hasMatch(p.trim());
}
