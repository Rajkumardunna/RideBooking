import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:geolocator/geolocator.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/format.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/bus/bus_search_screen.dart';
import 'package:ridebokking/features/home/home_shell.dart';
import 'package:ridebokking/features/local/local_ride_screen.dart';
import 'package:ridebokking/features/local/place_search.dart';

import 'helpers.dart';

Map<String, Object?> _city(int id, String name, String state, double lat, double lng,
        {bool bus = true, bool friendly = true, bool local = true}) =>
    {
      'id': id, 'name': name, 'state': state, 'code': name.substring(0, 3).toUpperCase(), 'latitude': lat, 'longitude': lng,
      'busEnabled': bus, 'friendlyRideEnabled': friendly, 'localRideEnabled': local,
    };

http.Response _ok(Object body) =>
    http.Response(jsonEncode(body), 200, headers: {'content-type': 'application/json; charset=utf-8'});

/// A Wi-Fi tablet: no place until Google "Location Accuracy" is on.
class _TabletGeo extends GeolocatorPlatform {
  bool accuracyOn = false;
  @override
  Future<bool> isLocationServiceEnabled() async => accuracyOn;
  @override
  Future<LocationPermission> checkPermission() async => LocationPermission.whileInUse;
  @override
  Future<Position> getCurrentPosition({LocationSettings? locationSettings}) => accuracyOn
      ? Future.value(Position(
          latitude: 16.70, longitude: 81.09, timestamp: DateTime(2026), accuracy: 30, altitude: 0, altitudeAccuracy: 0,
          heading: 0, headingAccuracy: 0, speed: 0, speedAccuracy: 0))
      : Future.error(const LocationServiceDisabledException());
  @override
  Future<Position?> getLastKnownPosition({bool forceLocationManager = false}) async => null;
}

void main() {
  final cities = [
    _city(1, 'Eluru', 'Andhra Pradesh', 16.71, 81.10),
    _city(2, 'Hyderabad', 'Telangana', 17.385, 78.4867),
  ];

  /// Records the bus search the results screen sends.
  Map<String, dynamic>? searched;
  final recentCalls = <String>[];

  Future<http.Response?> server(http.Request r) async {
    final p = r.url.path;
    if (p == '/api/public/cities') return _ok(cities);
    if (p == '/api/public/bus/places') {
      final q = r.url.queryParameters['q']!.toLowerCase();
      return _ok([
        for (final c in cities)
          if ('${c['name']}'.toLowerCase().startsWith(q)) {'cityId': c['id'], 'name': c['name'], 'state': c['state'], 'kind': 'CITY', 'busesRun': true},
      ]);
    }
    if (p.endsWith('/bus/search')) {
      searched = jsonDecode(r.body) as Map<String, dynamic>;
      return _ok(const []);
    }
    if (p == '/api/bus/searches/recent') {
      recentCalls.add(p);
      return _ok([
        {'fromCityId': 1, 'fromCity': 'Eluru', 'toCityId': 2, 'toCity': 'Hyderabad', 'journeyDate': '2099-01-05'},
        {'fromCityId': 2, 'fromCity': 'Hyderabad', 'toCityId': 1, 'toCity': 'Eluru', 'journeyDate': '2099-01-09'},
      ]);
    }
    return null;
  }

  setUp(() {
    searched = null;
    recentCalls.clear();
  });

  testWidgets('no location: the reason is shown under the name; a tap fixes it and shows the city', (tester) async {
    final geo = GeolocatorPlatform.instance = _TabletGeo();
    const channel = MethodChannel('ridebokking/location');
    tester.binding.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (_) async => {'on': true, 'network': geo.accuracyOn});
    addTearDown(() => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(channel, null));
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer(server));
    await s.loadServiceCities();

    await tester.pumpWidget(wrap(s, const Scaffold(body: CustomerHome())));
    await tester.pump(const Duration(seconds: 1));
    await tester.pump(); // draw the answer
    final line = find.byKey(const Key('home_location_problem'));
    expect(find.descendant(of: line, matching: find.text('Turn on Location Accuracy · Tap')), findsOneWidget);

    geo.accuracyOn = true; // OK on Google's box
    await tester.tap(line);
    await tester.pump(const Duration(seconds: 1));
    await tester.pump();
    expect(line, findsNothing);
    expect(find.text('Eluru, Andhra Pradesh'), findsOneWidget);
  });

  testWidgets('bus on: bus card comes first, From is the nearest city, rides card below; search sends date and filters',
      (tester) async {
    tester.view.physicalSize = const Size(1170, 2532);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.reset);
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer(server));
    await s.loadServiceCities();
    s.setServiceLocation(16.70, 81.09); // in Eluru

    await tester.pumpWidget(wrap(s, const Scaffold(body: CustomerHome())));
    await tester.pump(const Duration(seconds: 1));

    // Order: bus card above the "Rides in your city" card; both ride tiles present.
    final bus = find.byKey(const Key('service_bus'));
    final whereTo = find.byKey(const Key('where_to'));
    expect(bus, findsOneWidget);
    expect(whereTo, findsOneWidget);
    expect(tester.getTopLeft(bus).dy, lessThan(tester.getTopLeft(whereTo).dy));
    expect(find.byKey(const Key('service_local')), findsOneWidget);
    expect(find.byKey(const Key('service_friendly')), findsOneWidget);
    expect(find.text('Bus tickets'), findsOneWidget);
    expect(find.text('Rides in your city'), findsOneWidget);
    // The server did not name the vehicles: all three show.
    for (final v in ['BIKE', 'AUTO', 'CAB']) {
      expect(find.byKey(Key('home_vehicle_$v')), findsOneWidget);
    }

    // Location line and From filled with the nearest bus city.
    expect(find.text('Eluru, Andhra Pradesh'), findsOneWidget);
    expect(find.descendant(of: find.byKey(const Key('home_bus_from')), matching: find.text('Eluru')), findsOneWidget);

    // No "To" yet: a clear message, no search.
    await tester.tap(find.byKey(const Key('bus_search')));
    await tester.pump();
    expect(find.text('Please choose both cities'), findsOneWidget);

    // Choose To: type a few letters (any place in India is searched).
    await tester.tap(find.byKey(const Key('home_bus_to')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('bus_place_query')), 'hyd');
    await tester.pump(const Duration(milliseconds: 400));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(ListTile, 'Hyderabad'));
    await tester.pumpAndSettle();

    // Tomorrow + AC + Sleeper, then search.
    await tester.tap(find.byKey(const Key('home_bus_day_1')));
    await tester.tap(find.byKey(const Key('home_bus_ac')));
    await tester.tap(find.byKey(const Key('home_bus_SLEEPER')));
    await tester.pump();
    await tester.tap(find.byKey(const Key('bus_search')));
    await tester.pumpAndSettle();

    expect(find.byType(BusResultsScreen), findsOneWidget);
    final tomorrow = DateUtils.dateOnly(Fmt.istNow()).add(const Duration(days: 1));
    expect(searched?['fromCityId'], 1);
    expect(searched?['toCityId'], 2);
    expect(searched?['date'], '${tomorrow.year}-${'${tomorrow.month}'.padLeft(2, '0')}-${'${tomorrow.day}'.padLeft(2, '0')}');
    expect(searched?['ac'], true);
    expect(searched?['seatType'], 'SLEEPER');
    // The route is remembered for next time.
    expect(s.prefs.lastBusFrom, '1|Eluru');
    expect(s.prefs.lastBusTo, '2|Hyderabad');
  });

  testWidgets('LocalRide card: only vehicles with a fare; a vehicle opens the drop search and stays selected', (tester) async {
    tester.view.physicalSize = const Size(1080, 2424);
    tester.view.devicePixelRatio = 2.625;
    addTearDown(tester.view.reset);
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      final p = r.url.path;
      if (p == '/api/public/cities') {
        return _ok([
          {..._city(2, 'Hyderabad', 'Telangana', 17.385, 78.4867, friendly: false), 'localRideVehicles': ['BIKE', 'CAB']},
        ]);
      }
      if (p == '/api/public/places/search') return _ok([{'name': 'Charminar', 'address': 'Hyderabad', 'lat': 17.3616, 'lng': 78.4747}]);
      if (p == '/api/public/localride/estimate') {
        Map<String, Object> opt(String v, int total) =>
            {'vehicleType': v, 'open': true, 'availableDrivers': 1, 'pickupEtaMinutes': 3, 'fare': {'total': total}};
        return _ok({'cityId': 2, 'cityName': 'Hyderabad', 'distanceKm': 4, 'tripMinutes': 12, 'options': [opt('BIKE', 50), opt('CAB', 150)]});
      }
      return null;
    }));
    await s.loadServiceCities();
    s.setServiceLocation(17.39, 78.48);
    await tester.pumpWidget(wrap(s, const Scaffold(body: CustomerHome())));
    await tester.pump(const Duration(seconds: 1));

    expect(find.byKey(const Key('home_vehicle_BIKE')), findsOneWidget);
    expect(find.byKey(const Key('home_vehicle_CAB')), findsOneWidget);
    expect(find.byKey(const Key('home_vehicle_AUTO')), findsNothing);
    expect(find.byKey(const Key('service_friendly')), findsNothing);

    // Fixed steps: the "finding your location" spinner on the ride screen never settles in a test.
    Future<void> settle() async {
      for (var i = 0; i < 8; i++) {
        await tester.pump(const Duration(milliseconds: 150));
      }
    }

    await tester.tap(find.byKey(const Key('home_vehicle_CAB')));
    await settle();
    // "Where to?" is open: choose a drop, then a pickup (no GPS in the test).
    Future<void> choose() async {
      await tester.enterText(find.byType(TextField), 'char');
      await tester.pump(const Duration(milliseconds: 500));
      await settle();
      await tester.tap(find.widgetWithText(ListTile, 'Charminar'));
      await settle();
    }

    expect(find.byType(PlaceSearchScreen), findsOneWidget);
    await choose();
    expect(find.descendant(of: find.byKey(const Key('drop_field')), matching: find.text('Charminar')), findsOneWidget);
    await tester.tap(find.byKey(const Key('pickup_field')));
    await settle();
    await choose();
    final cab = tester.widget<RadioListTileLike>(find.widgetWithText(RadioListTileLike, 'Cab'));
    expect(cab.selected, isTrue);
  });

  testWidgets('swap exchanges From and To', (tester) async {
    final s = await makeState(prefs: {'language': 'en', 'lastBusFrom': '1|Eluru', 'lastBusTo': '2|Hyderabad'}, client: fakeServer(server));
    await tester.pumpWidget(wrap(s, const Scaffold(body: CustomerHome())));
    await tester.pump(const Duration(seconds: 1));
    Finder inRow(String key, String text) => find.descendant(of: find.byKey(Key(key)), matching: find.text(text));
    expect(inRow('home_bus_from', 'Eluru'), findsOneWidget);
    expect(inRow('home_bus_to', 'Hyderabad'), findsOneWidget);
    await tester.tap(find.byKey(const Key('home_bus_swap')));
    await tester.pump();
    expect(inRow('home_bus_from', 'Hyderabad'), findsOneWidget);
    expect(inRow('home_bus_to', 'Eluru'), findsOneWidget);
  });

  testWidgets('signed in: recent searches show as cards; Clear hides them on this phone', (tester) async {
    tester.view.physicalSize = const Size(1170, 2532);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.reset);
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer(server));
    s.user = UserView.fromJson({'id': 7, 'phone': '9000000000', 'fullName': 'Raj Kumar', 'roles': ['CUSTOMER']});
    await tester.pumpWidget(wrap(s, const Scaffold(body: CustomerHome())));
    await tester.pump(const Duration(seconds: 1));
    await tester.pump();
    expect(find.text('Recent searches'), findsOneWidget);
    expect(find.text('Eluru → Hyderabad'), findsWidgets);
    await tester.tap(find.byKey(const Key('recent_clear')));
    await tester.pump(const Duration(milliseconds: 300));
    await tester.pump();
    expect(find.text('Recent searches'), findsNothing);
    expect(s.prefs.hiddenRecentSearches, containsAll(['1-2-2099-01-05', '2-1-2099-01-09']));

    // Next time the home loads, the cleared ones stay hidden.
    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(wrap(s, const Scaffold(body: CustomerHome())));
    await tester.pump(const Duration(seconds: 1));
    await tester.pump();
    expect(find.text('Recent searches'), findsNothing);
    expect(recentCalls.length, 2);
  });

  testWidgets('BookTheBus off everywhere: the map-first home is kept, no bus card', (tester) async {
    cities
      ..clear()
      ..add(_city(1, 'Eluru', 'Andhra Pradesh', 16.71, 81.10, bus: false));
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer(server));
    await s.loadServiceCities();
    expect(s.services.bus, isFalse);
    await tester.pumpWidget(wrap(s, const Scaffold(body: CustomerHome())));
    await tester.pump(const Duration(seconds: 1));
    expect(find.byKey(const Key('home_bus_from')), findsNothing);
    expect(find.byKey(const Key('service_bus')), findsNothing);
    expect(find.byKey(const Key('where_to')), findsOneWidget);
    expect(find.byKey(const Key('service_local')), findsOneWidget);
  });
}
