import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/services_availability.dart';
import 'package:ridebokking/features/home/home_banners.dart';

import 'helpers.dart';

void main() {
  test('banners of services that are off are hidden; links map to screens or the browser', () {
    final list = [
      {'id': 1, 'title': 'Bus', 'service': 'BUS'},
      {'id': 2, 'title': 'Local', 'service': 'LOCAL_RIDE'},
      {'id': 3, 'title': 'All', 'service': 'ALL'},
    ];
    expect(visibleBanners(list, const ServiceAvailability(localRide: false)).map((b) => b['id']), [1, 3]);
    expect(bannerAction('https://ads.example/x'), 'web');
    expect(bannerAction('/bus/search'), 'bus');
    expect(bannerAction('/ride'), 'ride');
    expect(bannerAction('/carpool'), 'carpool');
    expect(bannerAction('javascript:alert(1)'), isNull);
    expect(bannerAction(null), isNull);
  });

  testWidgets('home shows live banners with an Ad label; none = nothing shown', (tester) async {
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path != '/api/public/banners') return null;
      return http.Response(jsonEncode([
        {'id': 5, 'title': 'Sankranti sale', 'imageUrl': 'https://cdn.invalid/s.jpg', 'linkUrl': null, 'service': 'ALL'},
      ]), 200, headers: {'content-type': 'application/json; charset=utf-8'});
    }));
    await tester.pumpWidget(wrap(s, const Scaffold(body: HomeBanners())));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('home_banners')), findsOneWidget);
    expect(find.text('Ad'), findsOneWidget);
    // The picture cannot load in tests: the title is shown instead
    expect(find.text('Sankranti sale'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());

    final empty = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async =>
        r.url.path == '/api/public/banners' ? http.Response('[]', 200) : null));
    await tester.pumpWidget(wrap(empty, const Scaffold(body: HomeBanners())));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('home_banners')), findsNothing);
    await tester.pumpWidget(const SizedBox());
  });
}
