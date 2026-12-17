import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:qr_flutter/qr_flutter.dart';
import 'package:ridebokking/features/bus/my_bookings_screen.dart';

import 'helpers.dart';

Map<String, dynamic> _pax(int id, String seat, String name, {String status = 'CONFIRMED'}) => {
      'id': id, 'seatNumber': seat, 'name': name, 'age': 30, 'gender': 'MALE', 'fare': 500, 'status': status, 'ticketNo': 'TKT$id',
      'qrToken': status == 'CONFIRMED' ? 'seat$id' : null, 'qrValid': status == 'CONFIRMED', 'qrContent': status == 'CONFIRMED' ? 'RBT:seat$id' : null,
    };

Map<String, dynamic> _booking(List<Map<String, dynamic>> pax, {String? token}) => {
      'id': 7, 'bookingRef': 'BTB7', 'status': 'CONFIRMED', 'totalAmount': 1500, 'paymentStatus': 'SUCCESS',
      'trip': {'tripId': 1, 'fromCity': 'Hyderabad', 'toCity': 'Vijayawada', 'departureAt': DateTime.now().add(const Duration(days: 2)).toUtc().toIso8601String(),
        'arrivalAt': DateTime.now().add(const Duration(days: 2, hours: 6)).toUtc().toIso8601String(), 'operatorName': 'Raj Travels', 'tripStatus': 'SCHEDULED', 'delayMinutes': 0},
      'passengers': pax, 'ticketToken': token, 'ticketQrContent': token == null ? null : 'https://rb.example/b/$token',
    };

Future<void> _show(WidgetTester tester, Map<String, dynamic> b) async {
  final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
    if (r.url.path == '/api/bus/bookings/7') return http.Response(jsonEncode(b), 200, headers: {'content-type': 'application/json; charset=utf-8'});
    return null;
  }));
  await tester.binding.setSurfaceSize(const Size(800, 3000));
  await tester.pumpWidget(wrap(s, const BookingDetailScreen(bookingId: 7)));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('a booking with several seats shows ONE QR for all seats with share-all and PDF-all', (tester) async {
    await _show(tester, _booking([_pax(1, 'L5', 'Arjun'), _pax(2, 'L6', 'Meena'), _pax(3, 'L7', 'Kiran')], token: 'bk1'));
    expect(find.byKey(const Key('booking_ticket')), findsOneWidget);
    expect(find.text('All tickets together (3)'), findsOneWidget);
    expect(find.text('Seat L5, L6, L7'), findsOneWidget);
    expect(find.byKey(const Key('wa_booking')), findsOneWidget);
    expect(find.byKey(const Key('pdf_booking')), findsOneWidget);
    final qrs = tester.widgetList<QrImageView>(find.byType(QrImageView)).toList();
    expect(qrs.length, 4); // booking QR + the 3 seat QRs (per-seat tickets keep working)
  });

  testWidgets('one seat, or no booking token: no extra booking ticket card', (tester) async {
    await _show(tester, _booking([_pax(1, 'L5', 'Arjun'), _pax(2, 'L6', 'Meena', status: 'CANCELLED')], token: 'bk1'));
    expect(find.byKey(const Key('booking_ticket')), findsNothing);
    await _show(tester, _booking([_pax(1, 'L5', 'Arjun'), _pax(2, 'L6', 'Meena')]));
    expect(find.byKey(const Key('booking_ticket')), findsNothing);
  });
}
