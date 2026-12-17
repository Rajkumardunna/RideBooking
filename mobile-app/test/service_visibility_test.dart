import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/core/services_availability.dart';
import 'package:ridebokking/features/home/home_shell.dart';

import 'helpers.dart';

City _city(int id, double lat, double lng, {bool bus = true, bool friendly = true, bool local = true}) =>
    City(id, 'C$id', 'TS', 'C$id', lat, lng, busEnabled: bus, friendlyRideEnabled: friendly, localRideEnabled: local);

Map<String, Object?> _json(int id, double lat, double lng, {bool bus = true, bool friendly = true, bool local = true}) => {
      'id': id, 'name': 'C$id', 'state': 'Telangana', 'code': 'C$id', 'latitude': lat, 'longitude': lng,
      'busEnabled': bus, 'friendlyRideEnabled': friendly, 'localRideEnabled': local,
    };

void main() {
  group('ServiceAvailability (Admin > Cities switches)', () {
    final hyd = _city(1, 17.385, 78.4867, local: false, friendly: false); // Hyderabad: both off
    final vja = _city(2, 16.506, 80.648); // Vijayawada: all on (~250 km away)

    test('no cities or unknown list shows everything', () {
      expect(ServiceAvailability.from(const []), ServiceAvailability.all);
    });

    test('without a location: shown while any active city has it on', () {
      expect(ServiceAvailability.from([hyd]), const ServiceAvailability(bus: true, friendlyRide: false, localRide: false));
      expect(ServiceAvailability.from([hyd, vja]), ServiceAvailability.all);
    });

    test('with a location: LocalRide and FriendlyRide follow the nearby city; bus stays', () {
      final inHyd = ServiceAvailability.from([hyd, vja], lat: 17.44, lng: 78.35);
      expect(inHyd, const ServiceAvailability(bus: true, friendlyRide: false, localRide: false));
      final inVja = ServiceAvailability.from([hyd, vja], lat: 16.52, lng: 80.62);
      expect(inVja, ServiceAvailability.all);
    });

    test('a nearby bus-stop village with the rides off does not hide them when the city is on', () {
      final village = _city(3, 17.40, 78.50, local: false, friendly: false);
      final hydOn = _city(1, 17.385, 78.4867);
      expect(ServiceAvailability.from([village, hydOn], lat: 17.39, lng: 78.49), ServiceAvailability.all);
    });

    test('bus is hidden only when it is off in every city', () {
      expect(ServiceAvailability.from([_city(1, 17, 78, bus: false)]).bus, isFalse);
      expect(ServiceAvailability.from([_city(1, 17, 78, bus: false), _city(2, 30, 70)]).bus, isTrue);
    });

    test('City.fromJson reads the switches; missing means on', () {
      final c = City.fromJson({'id': 1, 'name': 'X', 'latitude': 1, 'longitude': 2, 'localRideEnabled': false});
      expect(c.localRideEnabled, isFalse);
      expect(c.friendlyRideEnabled, isTrue);
      expect(c.busEnabled, isTrue);
    });
  });

  testWidgets('home and My Trips hide LocalRide and FriendlyRide when they are off', (tester) async {
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path == '/api/public/cities') {
        return http.Response(jsonEncode([_json(1, 17.385, 78.4867, local: false, friendly: false)]), 200,
            headers: {'content-type': 'application/json'});
      }
      return null;
    }));
    await s.loadServiceCities();
    expect(s.services, const ServiceAvailability(bus: true, friendlyRide: false, localRide: false));

    await tester.pumpWidget(wrap(s, const Scaffold(body: CustomerHome())));
    await tester.pump(const Duration(seconds: 1));
    expect(find.byKey(const Key('service_bus')), findsOneWidget);
    expect(find.byKey(const Key('service_local')), findsNothing);
    expect(find.byKey(const Key('service_friendly')), findsNothing);
    expect(find.byKey(const Key('where_to')), findsNothing);

    await tester.pumpWidget(wrap(s, const MyTripsScreen()));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('LocalRide'), findsNothing);
    expect(find.text('FriendlyRide'), findsNothing);
    expect(find.byType(TabBar), findsNothing);
  });

  testWidgets('all services on (city list not loaded): My Trips keeps all three tabs', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    expect(s.services, ServiceAvailability.all);
    await tester.pumpWidget(wrap(s, const MyTripsScreen()));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('LocalRide'), findsOneWidget);
    expect(find.text('FriendlyRide'), findsOneWidget);
  });
}
