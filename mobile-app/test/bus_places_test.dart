import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/bus/bus_search_screen.dart';
import 'package:ridebokking/ui/bus_place_picker.dart';

import 'helpers.dart';

http.Response _json(Object b) => http.Response(jsonEncode(b), 200, headers: {'content-type': 'application/json; charset=utf-8'});

void main() {
  test('a village from the all-India list has no city id and keeps its mandal, district and state', () {
    final v = busPlaceFromJson({'name': 'Pothavaram', 'subDistrict': 'Nallajerla', 'district': 'East Godavari', 'state': 'Andhra Pradesh', 'kind': 'VILLAGE'});
    expect(isUnlistedPlace(v), isTrue);
    expect(v.state, 'Nallajerla, East Godavari, Andhra Pradesh');
    final c = busPlaceFromJson({'cityId': 5, 'name': 'Hyderabad', 'state': 'Telangana', 'kind': 'CITY'});
    expect(isUnlistedPlace(c), isFalse);
    expect(c.id, 5);
    expect(sameBusPlace(v, c), isFalse);
    expect(sameBusPlace(v, busPlaceFromJson({'name': 'pothavaram', 'subDistrict': 'Nallajerla', 'district': 'East Godavari', 'state': 'Andhra Pradesh'})), isTrue);
    expect(sameBusPlace(v, busPlaceFromJson({'name': 'Pothavaram', 'subDistrict': 'Devipatnam', 'district': 'Polavaram', 'state': 'Andhra Pradesh'})), isFalse);
  });

  testWidgets('typing finds any village in India and the field shows it', (tester) async {
    final queries = <String>[];
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path == '/api/public/bus/places') {
        queries.add(r.url.queryParameters['q']!);
        return _json([
          {'cityId': 1, 'name': 'Hyderabad', 'state': 'Telangana', 'kind': 'CITY', 'busesRun': true},
          {'name': 'Pothavaram', 'subDistrict': 'Nallajerla', 'district': 'East Godavari', 'state': 'Andhra Pradesh', 'kind': 'VILLAGE', 'busesRun': false},
        ]);
      }
      return _json([]);
    }));
    City? picked;
    await tester.pumpWidget(wrap(s, Scaffold(body: StatefulBuilder(
      builder: (context, set) => BusPlaceField(label: 'From', place: picked, onChanged: (c) => set(() => picked = c)),
    ))));
    await tester.pumpAndSettle();
    await tester.tap(find.byType(BusPlaceField));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('bus_place_query')), 'p');
    await tester.pump(const Duration(milliseconds: 400));
    expect(queries, isEmpty, reason: 'one letter is not searched');
    expect(find.text('Type at least 2 letters of the place name'), findsOneWidget);
    await tester.enterText(find.byKey(const Key('bus_place_query')), 'pot');
    await tester.pump(const Duration(milliseconds: 400));
    await tester.pumpAndSettle();
    expect(queries, ['pot']);
    expect(find.text('Buses'), findsOneWidget, reason: 'places where buses run are marked');
    await tester.tap(find.text('Pothavaram'));
    await tester.pumpAndSettle();
    expect(picked?.id, 0);
    expect(find.text('Pothavaram, Nallajerla, East Godavari, Andhra Pradesh'), findsOneWidget);
  });

  testWidgets('a route with a village that has no buses says No buses found and asks the server nothing', (tester) async {
    final paths = <String>[];
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      paths.add(r.url.path);
      return _json([]);
    }));
    await tester.pumpWidget(wrap(s, BusResultsScreen(
      from: City(0, 'Pothavaram', 'Nallajerla, East Godavari, Andhra Pradesh', '', 0, 0),
      to: City(1, 'Hyderabad', 'Telangana', '', 0, 0),
      date: DateTime.now(),
      passengers: 1,
    )));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('no_route')), findsOneWidget);
    expect(find.text('No buses found'), findsOneWidget);
    expect(find.textContaining('from Pothavaram to Hyderabad'), findsOneWidget);
    expect(paths.where((p) => p.contains('/bus/')), isEmpty);
  });
}
