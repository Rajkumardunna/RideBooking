import 'package:intl/intl.dart';

/// Formatting helpers (money in rupees, dates, durations).
class Fmt {
  static String money(num? v) {
    final f = NumberFormat.currency(locale: 'en_IN', symbol: '₹', decimalDigits: (v ?? 0) % 1 == 0 ? 0 : 2);
    return f.format(v ?? 0);
  }

  static const _ist = Duration(hours: 5, minutes: 30);

  /// Buses and rides run on Indian time, so moments from the server (UTC) are shown in it on every phone.
  /// Dates picked on the phone are not UTC and stay as they are.
  static DateTime _shown(DateTime d) => d.isUtc ? d.add(_ist) : d;

  /// The Indian clock now, for "today" and date pickers, also when the phone uses another time zone.
  static DateTime istNow() {
    final n = DateTime.now().toUtc().add(_ist);
    return DateTime(n.year, n.month, n.day, n.hour, n.minute, n.second);
  }

  /// The moment of a date and time picked in Indian time.
  static DateTime istToUtc(DateTime d) => DateTime.utc(d.year, d.month, d.day, d.hour, d.minute).subtract(_ist);

  static String date(DateTime? d) => d == null ? '-' : DateFormat('d MMM yyyy').format(_shown(d));
  static String time(DateTime? d) => d == null ? '-' : DateFormat('HH:mm').format(_shown(d));
  static String dateTime(DateTime? d) => d == null ? '-' : DateFormat('d MMM, HH:mm').format(_shown(d));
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
