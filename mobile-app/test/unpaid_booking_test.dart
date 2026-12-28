import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/app.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/bus/bus_booking_screens.dart';
import 'package:ridebokking/features/driver/driver_home_screen.dart';
import 'package:ridebokking/features/profile/profile_screen.dart';

import 'helpers.dart';

http.Response _json(Object body, [int status = 200]) =>
    http.Response(jsonEncode(body), status, headers: {'content-type': 'application/json; charset=utf-8'});

void main() {
  testWidgets('a seat held by the own unpaid booking: pay or cancel it, not "taken by someone else"', (tester) async {
    final posts = <String>[];
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.method == 'POST') posts.add(r.url.path);
      if (r.url.path.endsWith('/seats')) {
        return _json([
          {'seatNumber': 'A1', 'deck': 'LOWER', 'row': 0, 'col': 0, 'seatType': 'SEATER', 'position': 'WINDOW', 'status': 'LOCKED', 'lockedByMe': true, 'price': 650}
        ]);
      }
      if (r.url.path.endsWith('/lock')) {
        return _json({'code': 'UNPAID_BOOKING_EXISTS', 'message': 'You already have an unpaid booking', 'details': {'bookingId': '41'}}, 409);
      }
      if (r.url.path.endsWith('/release')) return _json({'id': 41, 'status': 'EXPIRED'});
      return null;
    }));
    s.user = UserView(id: 5, phone: '9000000020', fullName: 'Nissy', roles: {'CUSTOMER'});
    await tester.binding.setSurfaceSize(const Size(600, 1600));
    await tester.pumpWidget(wrap(s, const SeatMapScreen(tripId: 7, card: {'operatorName': 'Nissy Travels'})));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();
    expect(find.text('You have an unpaid booking'), findsOneWidget);
    expect(find.text('Pay now'), findsOneWidget);
    await tester.tap(find.text('Cancel that booking'));
    await tester.pumpAndSettle();
    expect(posts, contains('/api/bus/bookings/41/release'));
    expect(find.text('You have an unpaid booking'), findsNothing);
  });

  testWidgets('the About box keeps the logo at its own size, above the text', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    await tester.binding.setSurfaceSize(const Size(400, 900));
    await tester.pumpWidget(wrap(s, Builder(builder: (c) => TextButton(onPressed: () => ProfileScreen.showAbout(c), child: const Text('open')))));
    await tester.pumpAndSettle();
    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();
    expect(tester.getSize(find.byType(BrandMark)), const Size(48, 48));
  });

  testWidgets('ride history: estimate next to the final fare, and cash can still be confirmed', (tester) async {
    var paid = false;
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path.endsWith('/cash-collected')) {
        paid = true;
        return _json({'id': 9});
      }
      if (r.url.path == '/api/driver/localride/rides') {
        return _json([
          {'id': 9, 'rideRef': 'LR9', 'status': 'COMPLETED', 'paymentStatus': paid ? 'PAID' : 'UNPAID', 'estFare': 117, 'finalFare': 93, 'requestedAt': '2026-12-28T10:00:00Z'}
        ]);
      }
      return null;
    }));
    await tester.pumpWidget(wrap(s, const DriverRideHistory()));
    await tester.pumpAndSettle();
    expect(find.textContaining('LR9 · ₹93'), findsOneWidget);
    expect(find.textContaining('Estimated fare: ₹117'), findsOneWidget);
    expect(find.textContaining('Not paid yet'), findsOneWidget);
    await tester.tap(find.text('Cash collected'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Yes'));
    await tester.pumpAndSettle();
    expect(paid, isTrue);
    expect(find.textContaining('Not paid yet'), findsNothing);
  });
}
