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
    expect(bannerAction('tel:+919876543210'), 'tel');
    expect(bannerAction('tel:abc'), isNull);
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
    // The title is on the banner (and in place of the picture, which cannot load in tests)
    expect(find.text('Sankranti sale'), findsWidgets);
    await tester.pumpWidget(const SizedBox());

    final empty = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async =>
        r.url.path == '/api/public/banners' ? http.Response('[]', 200) : null));
    await tester.pumpWidget(wrap(empty, const Scaffold(body: HomeBanners())));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('home_banners')), findsNothing);
    await tester.pumpWidget(const SizedBox());
  });

  test('uploaded ad photos get the server address; promote link from the customer website address', () {
    expect(adImageUrl('/api/public/ad-images/a.jpg', 'https://api.example/'), 'https://api.example/api/public/ad-images/a.jpg');
    expect(adImageUrl('https://cdn.x/a.jpg', 'https://api.example'), 'https://cdn.x/a.jpg');
    expect(PromoteBusinessCard.promoteUrl('https://rb.example/'), 'https://rb.example/promote');
    expect(PromoteBusinessCard.promoteUrl(null), isNull);
    expect(PromoteBusinessCard.promoteUrl('javascript:x'), isNull);
  });

  testWidgets('no ads from the server (all ads switched off): no banner, no Offers row, no empty gap', (tester) async {
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path != '/api/public/banners') return null;
      return http.Response('[]', 200, headers: {'content-type': 'application/json; charset=utf-8'});
    }));
    final ads = loadHomeAds(s);
    await tester.pumpWidget(wrap(s, Scaffold(body: SingleChildScrollView(child: Column(children: [HomeBanners(ads: ads), HomeOffers(ads: ads)])))));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('home_banners')), findsNothing);
    expect(find.byKey(const Key('home_offers')), findsNothing);
    expect(find.text('Offers near you'), findsNothing);
    expect(tester.getSize(find.byType(HomeBanners)).height, 0);
    expect(tester.getSize(find.byType(HomeOffers)).height, 0);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('top banner shows one line and the button word; Offers row shows every ad as a card', (tester) async {
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path != '/api/public/banners') return null;
      return http.Response(jsonEncode([
        {'id': 5, 'title': 'Sri Sai Sweets', 'subtitle': 'Kaja 10% off', 'buttonLabel': 'Chat on WhatsApp', 'imageUrl': '/api/public/ad-images/x.jpg', 'linkUrl': 'https://wa.me/919876543210', 'service': 'ALL'},
        {'id': 6, 'title': 'Raju Driving School', 'imageUrl': 'https://cdn.invalid/r.jpg', 'linkUrl': 'tel:+919123456789', 'service': 'ALL'},
      ]), 200, headers: {'content-type': 'application/json; charset=utf-8'});
    }));
    final ads = loadHomeAds(s);
    await tester.pumpWidget(wrap(s, Scaffold(body: ListView(children: [HomeBanners(ads: ads), HomeOffers(ads: ads)]))));
    await tester.pumpAndSettle();
    expect(find.text('Kaja 10% off'), findsWidgets);
    expect(find.text('Chat on WhatsApp'), findsWidgets);
    expect(find.byKey(const Key('home_offers')), findsOneWidget);
    expect(find.text('Offers near you'), findsOneWidget);
    expect(find.text('Sponsored'), findsWidgets);
    // A tel: ad without a button word gets "View"
    expect(find.text('View'), findsWidgets);
    await tester.pumpWidget(const SizedBox());
  });
}
