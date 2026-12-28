import 'dart:convert';

import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:latlong2/latlong.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/app_state.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/bus/bus_search_screen.dart';
import 'package:ridebokking/features/bus/my_bookings_screen.dart';
import 'package:ridebokking/features/home/home_shell.dart';
import 'package:ridebokking/features/local/road_line.dart';

import 'helpers.dart';

http.Response _json(Object body) => http.Response(jsonEncode(body), 200, headers: {'content-type': 'application/json; charset=utf-8'});

Future<AppState> _signedIn({Map<String, Object> prefs = const {}, Future<http.Response?> Function(http.Request)? server}) async {
  final s = await makeState(prefs: {'language': 'en', ...prefs}, client: fakeServer(server));
  s.user = UserView(id: 5, phone: '9000000030', fullName: 'Nissy', roles: {'CUSTOMER', 'DRIVER'});
  return s;
}

const _card = {
  'tripId': 1,
  'operatorName': 'Nissy Travels',
  'ac': true,
  'seatType': 'SLEEPER',
  'amenities': ['READING_LIGHT', 'WIFI'],
  'departureAt': '2027-01-05T15:30:00Z',
  'arrivalAt': '2027-01-05T21:30:00Z',
  'durationMinutes': 360,
  'availableSeats': 20,
  'fromPrice': 600,
};

void main() {
  testWidgets('switching driver mode opens the first page (Home or Drive), never Alerts', (tester) async {
    await tester.binding.setSurfaceSize(const Size(500, 1200));
    final s = await _signedIn();
    await s.setDriverMode(true);
    await tester.pumpWidget(wrap(s, const HomeShell()));
    await tester.pump(const Duration(seconds: 1));
    int tab() => tester.widget<NavigationBar>(find.byType(NavigationBar)).selectedIndex;
    int tabs() => tester.widget<NavigationBar>(find.byType(NavigationBar)).destinations.length;

    await tester.tap(find.byIcon(Icons.person_outline_rounded).last);
    await tester.pump(const Duration(milliseconds: 500));
    expect((tabs(), tab()), (3, 2)); // driver > Profile
    await s.setDriverMode(false);
    await tester.pump(const Duration(milliseconds: 500));
    expect((tabs(), tab()), (4, 0)); // customer > Home

    await tester.tap(find.byIcon(Icons.person_outline_rounded).last);
    await tester.pump(const Duration(milliseconds: 500));
    expect(tab(), 3);
    await s.setDriverMode(true);
    await tester.pump(const Duration(milliseconds: 500));
    expect((tabs(), tab()), (3, 0)); // driver > Drive
    await tester.pumpWidget(const SizedBox());
    await tester.pump(const Duration(seconds: 5));
  });

  for (final (lang, labels, shown) in [
    ('en', <String, String>{}, 'Reading light · Wi-Fi'),
    ('te', {'READING_LIGHT': 'Reading light', 'WIFI': 'Wi-Fi'}, 'రీడింగ్ లైట్ · వై-ఫై'),
    ('te', {'READING_LIGHT': 'Night lamp', 'WIFI': 'Wi-Fi'}, 'Night lamp · వై-ఫై'),
  ]) {
    testWidgets('bus facilities have names, not codes ($lang $labels)', (tester) async {
      final s = await _signedIn(prefs: {'language': lang});
      s.config = AppConfig.fromJson({'amenityLabels': labels});
      await tester.pumpWidget(wrap(s, const Scaffold(body: SingleChildScrollView(child: BusTripCard(card: _card, passengers: 1)))));
      await tester.pumpAndSettle();
      expect(find.text(shown), findsOneWidget);
    });
  }

  testWidgets('a finished trip says Completed for the booking, the trip and the ticket', (tester) async {
    await tester.binding.setSurfaceSize(const Size(600, 1600));
    final s = await _signedIn(server: (r) async => r.url.path == '/api/bus/bookings/7'
        ? _json({
            'id': 7,
            'bookingRef': 'BT7',
            'status': 'CONFIRMED',
            'displayStatus': 'COMPLETED',
            'totalAmount': 600,
            'trip': {'fromCity': 'Pothavaram', 'toCity': 'Hyderabad', 'departureAt': '2026-12-22T15:30:00Z', 'arrivalAt': '2026-12-22T21:30:00Z', 'tripStatus': 'ARRIVED'},
            'passengers': [
              {'id': 1, 'name': 'Nissy', 'age': 30, 'gender': 'FEMALE', 'seatNumber': 'L1', 'fare': 600, 'status': 'CONFIRMED'}
            ],
          })
        : null);
    await tester.pumpWidget(wrap(s, const BookingDetailScreen(bookingId: 7)));
    await tester.pumpAndSettle();
    expect(find.text('Completed'), findsNWidgets(3));
    expect(find.text('Confirmed'), findsNothing);
    expect(find.text('ARRIVED'), findsNothing);
  });

  group('road line', () {
    const a = LatLng(17.49, 78.40), b = LatLng(17.50, 78.42);
    Future<Polyline> line(WidgetTester tester, Object answer) async {
      final s = await _signedIn(server: (r) async => r.url.path == '/api/public/places/route' ? _json(answer) : null);
      await tester.pumpWidget(wrap(
          s,
          FlutterMap(
              options: const MapOptions(initialCenter: a, initialZoom: 13), children: const [RoadLineLayer(from: a, to: b), MapCredit()])));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      return tester.widget<PolylineLayer>(find.byType(PolylineLayer)).polylines.single;
    }

    testWidgets('follows the road the server gives', (tester) async {
      final l = await line(tester, {
        'points': [
          [17.49, 78.40],
          [17.51, 78.41],
          [17.50, 78.42]
        ]
      });
      expect(l.points, [a, const LatLng(17.51, 78.41), b]);
      expect(l.pattern, const StrokePattern.solid());
      expect(find.textContaining('Fix the map'), findsOneWidget);
    });

    testWidgets('stays a dashed straight line without one', (tester) async {
      final l = await line(tester, {'points': []});
      expect(l.points, [a, b]);
      expect(l.pattern, isNot(const StrokePattern.solid()));
    });
  });
}
