import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/app.dart';
import 'package:ridebokking/core/branding.dart';
import 'package:ridebokking/core/intro_policy.dart';
import 'package:ridebokking/features/auth/login_screen.dart';
import 'package:ridebokking/core/journey_quotes.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/core/splash_messages.dart';
import 'package:ridebokking/core/route_places.dart';
import 'package:ridebokking/features/intro/journey_splash.dart';
import 'package:ridebokking/features/intro/route_stars_scene.dart';

import 'helpers.dart';

final _morning = DateTime(2026, 12, 17, 7, 30);
Widget _splash({bool countLaunch = false}) =>
    Scaffold(body: JourneySplash(clock: () => _morning, countLaunch: countLaunch));

String _text(WidgetTester t, String key) => t.widget<Text>(find.byKey(Key(key))).data!;

double _opacityOf(WidgetTester t, String key) =>
    t.widget<Opacity>(find.ancestor(of: find.byKey(Key(key)), matching: find.byType(Opacity)).first).opacity;

void main() {
  group('splash settings', () {
    test('mode: disabled → static, reduced motion → setting, slow phone → fallback', () {
      const c = SplashConfig();
      expect(splashModeFor(c, reduceMotion: false, lowEnd: false), SplashMode.full);
      expect(splashModeFor(const SplashConfig(enabled: false), reduceMotion: false, lowEnd: false), SplashMode.staticLayout);
      expect(splashModeFor(c, reduceMotion: true, lowEnd: false), SplashMode.staticLayout);
      expect(splashModeFor(const SplashConfig(reducedMotion: ReducedMotion.fade), reduceMotion: true, lowEnd: false), SplashMode.fade);
      expect(splashModeFor(c, reduceMotion: false, lowEnd: true), SplashMode.simple);
      expect(splashModeFor(const SplashConfig(lowEndFallback: LowEndFallback.staticLayout), reduceMotion: false, lowEnd: true),
          SplashMode.staticLayout);
    });

    test('server values are parsed safely (clamped duration, unknown vehicles dropped)', () {
      final c = SplashConfig.fromJson({
        'enabled': true, 'durationMs': 99999, 'vehicles': ['BUS', 'PLANE', 'AUTO', 'BUS'],
        'routeStyle': 'GLOW', 'reducedMotion': 'FADE', 'lowEndFallback': 'STATIC',
      });
      expect(c.duration, const Duration(milliseconds: 6000));
      expect(c.vehicles, [SplashVehicle.bus, SplashVehicle.auto]);
      expect(c.routeStyle, RouteStyle.glow);
      expect(c.reducedMotion, ReducedMotion.fade);
      expect(c.lowEndFallback, LowEndFallback.staticLayout);
      expect(SplashConfig.fromJson(null).vehicles, SplashVehicle.values);
      expect(SplashConfig.fromJson({'vehicles': []}).vehicles, SplashVehicle.values);
    });

    test('all four vehicle types are on screen together, in two lanes moving in opposite directions', () {
      final start = {for (final v in SplashVehicle.values) v: SplashTraffic.place(v, 0)};
      for (final p in start.values) {
        expect(p.x, inInclusiveRange(0.05, 0.95)); // visible at once
      }
      final far = start.values.where((p) => p.far).toList();
      final near = start.values.where((p) => !p.far).toList();
      expect(far, hasLength(2));
      expect(near, hasLength(2));
      expect(far.every((p) => !p.facingLeft), isTrue);
      expect(near.every((p) => p.facingLeft), isTrue);
      // After one second the far lane has moved right and the near lane left.
      expect(SplashTraffic.place(SplashVehicle.bus, 1).x, greaterThan(start[SplashVehicle.bus]!.x));
      expect(SplashTraffic.place(SplashVehicle.car, 1).x, lessThan(start[SplashVehicle.car]!.x));
      // Every vehicle stays on screen for the whole drive, and the two vehicles of a lane never overlap.
      final scene = SplashScene.of(const Size(400, 800));
      for (var t = 0.0; t <= SplashTraffic.driveSeconds + 1; t += 0.25) {
        for (final v in SplashVehicle.values) {
          final p = SplashTraffic.place(v, t);
          final half = scene.length(v, far: p.far) / 2 / 400;
          expect(p.x - half, greaterThanOrEqualTo(0), reason: '$v at $t s');
          expect(p.x + half, lessThanOrEqualTo(1), reason: '$v at $t s');
        }
        double gap(SplashVehicle a, SplashVehicle b) => (SplashTraffic.place(a, t).x - SplashTraffic.place(b, t).x).abs() * 400 -
            (scene.length(a, far: SplashTraffic.place(a, t).far) + scene.length(b, far: SplashTraffic.place(b, t).far)) / 2;
        expect(gap(SplashVehicle.bus, SplashVehicle.bike), greaterThan(10));
        expect(gap(SplashVehicle.car, SplashVehicle.auto), greaterThan(10));
      }
    });

    test('traffic eases to a stop and never jumps', () {
      expect(SplashTraffic.travelled(0), 0);
      final end = SplashTraffic.travelled(SplashTraffic.driveSeconds);
      expect(SplashTraffic.travelled(SplashTraffic.driveSeconds + 30), end);
      var last = 0.0;
      for (var t = 0.1; t <= SplashTraffic.driveSeconds; t += 0.1) {
        final d = SplashTraffic.travelled(t);
        expect(d, greaterThanOrEqualTo(last));
        expect(d - last, lessThanOrEqualTo(0.1 + 1e-9));
        last = d;
      }
    });

    test('realistic proportions: bus > car > auto > bike, far lane smaller, text above the traffic', () {
      final scene = SplashScene.of(const Size(400, 800));
      double len(SplashVehicle v) => scene.length(v, far: false);
      expect(len(SplashVehicle.bus), greaterThan(len(SplashVehicle.car)));
      expect(len(SplashVehicle.car), greaterThan(len(SplashVehicle.auto)));
      expect(len(SplashVehicle.auto), greaterThan(len(SplashVehicle.bike)));
      expect(scene.length(SplashVehicle.car, far: true), lessThan(len(SplashVehicle.car)));
      expect(scene.laneY(far: true), lessThan(scene.laneY(far: false)));
      expect(scene.textBottom, lessThan(scene.roadTop + scene.roadHeight));
      expect(scene.textBottom, greaterThan(400));
    });

    test('text lines appear one after another', () {
      expect(SplashTimeline.text(0, 0.3), 0);
      expect(SplashTimeline.text(0, 0.6), 1);
      expect(SplashTimeline.text(1, 0.45), lessThan(SplashTimeline.text(0, 0.45)));
      expect(SplashTimeline.text(5, 1.0), 1);
    });

    test('scene: Route of stars by default, the earlier road on request', () {
      expect(const SplashConfig().scene, SplashSceneStyle.routeStars);
      expect(SplashConfig.fromJson({'scene': 'ROAD'}).scene, SplashSceneStyle.road);
      expect(SplashConfig.fromJson({'scene': 'ROUTE_STARS'}).scene, SplashSceneStyle.routeStars);
      expect(SplashConfig.fromJson({'scene': 'PLANE'}).scene, SplashSceneStyle.routeStars);
    });

    test('route of stars: cities inside the map box, route head loops with a pause', () {
      final p = RouteStarsPainter(
          seconds: ValueNotifier(0), part: DayPart.night, mapTop: 0.56, mapBottom: 0.83,
          centre: const Offset(200, 120), logo: 80, glow: 1, reveal: 1);
      const size = Size(400, 800);
      for (var i = 0; i < routeSlots.length; i++) {
        final c = p.city(i, size);
        expect(c.dx, inInclusiveRange(20, 380));
        expect(c.dy, inInclusiveRange(800 * 0.56, 800 * 0.83));
      }
      expect(p.pointAt(0, size), p.city(routeOrder.first, size));
      expect((p.pointAt(1, size) - p.city(routeOrder.last, size)).distance, lessThan(0.001));
      expect(routeProgress(0), 0);
      expect(routeProgress(routeStartDelay), 0);
      expect(routeProgress(routeStartDelay + 1.5), closeTo(0.5, 1e-9));
      expect(routeProgress(routeStartDelay + routeLoopSeconds - 1e-6), closeTo(1, 1e-6)); // whole loop in 3 s
      expect(routeProgress(routeStartDelay + 1.15 * routeLoopSeconds), closeTo(0, 1e-9)); // starts again
      expect(routeFirstLoopDone, lessThan(3.6));
      expect(routeSky.keys, unorderedEquals(DayPart.values));
      expect(routeHorizon.keys, unorderedEquals(DayPart.values));
    });

    test('route of stars: always starts and ends at Pothavaram, the top stop', () {
      expect(routeOrder.first, 0);
      expect(routeOrder.last, 0);
      for (final slots in [routeSlots, routeSlots8]) {
        for (final c in slots.skip(1)) {
          expect(c.$2, greaterThan(slots.first.$2));
        }
      }
      expect(routeOrderFor(8), [0, 1, 2, 3, 4, 5, 6, 7, 0]);
      expect(routeOrderFor(6), routeOrder);
      for (final st in [null, 'Gujarat', 'Telangana', 'Andhra Pradesh', 'Nowhere']) {
        final p = routePlacesFor(st);
        expect(p.first, 'Pothavaram', reason: '$st');
        expect(p, hasLength(routeSlotsFor(p.length).length), reason: '$st');
        expect(p.length, st == 'Nowhere' || st == null ? 8 : 6, reason: '$st');
      }
      expect(RouteStarsPainter(seconds: ValueNotifier(0), part: DayPart.night, mapTop: 0.5, mapBottom: 0.8,
              centre: Offset.zero, logo: 80, glow: 0, reveal: 1).places.first, 'Pothavaram');
    });

    test('route places follow the user\'s state: Gujarat sees Gujarat places, unknown sees Vizag first after Pothavaram', () {
      expect(routePlacesFor('Gujarat'), ['Pothavaram', 'Ahmedabad', 'Surat', 'Vadodara', 'Rajkot', 'Bhavnagar']);
      expect(routePlacesFor('TELANGANA').skip(1).first, 'Hyderabad');
      expect(routePlacesFor('Orissa').skip(1).first, 'Bhubaneswar');
      expect(routePlacesFor(null), ['Pothavaram', 'Vizag', 'Hyderabad', 'Delhi', 'Mumbai', 'Bengaluru', 'Kolkata', 'Chennai']);
      expect(stateNear(23.03, 72.58), 'Gujarat'); // Ahmedabad
      expect(stateNear(17.44, 78.38), 'Telangana'); // Hyderabad, Hitec City
      expect(stateNear(17.72, 83.30), 'Andhra Pradesh'); // Vizag
      expect(stateNear(16.72, 81.10), 'Andhra Pradesh'); // Eluru
      expect(stateNear(13.05, 80.25), 'Tamil Nadu'); // Chennai
      expect(stateNear(19.10, 72.90), 'Maharashtra'); // Mumbai
      expect(stateNear(12.95, 77.60), 'Karnataka'); // Bengaluru
      expect(stateNear(28.45, 77.05), 'Haryana'); // Gurugram
      expect(stateNear(40.7, -74.0), isNull); // New York
      for (final s in statePlaces) {
        expect(s.$2, hasLength(5), reason: s.$1);
        for (final n in s.$2) {
          expect(RegExp(r'^[\x20-\x7E]+$').hasMatch(n), isTrue, reason: n);
        }
      }
    });
  });

  group('splash words', () {
    test('time of day: morning 5-11, afternoon 11-16, evening 16-20, night 20-5', () {
      DayPart at(int h) => dayPartOf(DateTime(2026, 12, 17, h, 10));
      expect(at(4), DayPart.night);
      expect(at(5), DayPart.morning);
      expect(at(10), DayPart.morning);
      expect(at(11), DayPart.afternoon);
      expect(at(15), DayPart.afternoon);
      expect(at(16), DayPart.evening);
      expect(at(19), DayPart.evening);
      expect(at(20), DayPart.night);
      expect(at(23), DayPart.night);
      expect(splashGreetingFor(DateTime(2026, 1, 1, 7)).$1, 'Good morning!');
      expect(splashGreetingFor(DateTime(2026, 1, 1, 21)).$1, 'Travelling tonight?');
    });

    test('blessing changes on every open; none repeats until all are shown; never twice in a row', () {
      final all = journeyQuotes['en']!;
      final firstRound = [for (var i = 0; i < all.length; i++) splashBlessingFor(i)];
      expect(firstRound.toSet(), hasLength(all.length));
      String? last;
      for (var i = 0; i < all.length * 4; i++) {
        final b = splashBlessingFor(i);
        expect(b, isNot(last), reason: 'open $i');
        last = b;
      }
      final faithFree = [for (var i = 0; i < 200; i++) splashBlessingFor(i, includeFaith: false)];
      for (final f in faithQuoteIndexes) {
        expect(faithFree, isNot(contains(all[f])));
      }
    });

    test('words are English only and never name the server environment', () {
      final words = [
        for (final g in splashGreetings.values) ...[g.$1, g.$2],
        ...journeyQuotes['en']!,
        ...routePlacesFor(null),
      ];
      for (final w in words) {
        expect(RegExp(r'^[\x20-\x7E]+$').hasMatch(w), isTrue, reason: w);
        expect(RegExp(r'\b(DEV|TEST|TESTING|Testing|Test|Sandbox)\b').hasMatch(w), isFalse, reason: w);
      }
    });
  });

  group('branding text', () {
    String tr(String k) => 'built-in:$k';

    test('language override, then all-language override, then the built-in translation', () {
      final b = BrandingConfig.fromJson({
        'appName': 'RideBooking',
        'services': [{'code': 'BUS', 'name': 'BookTheBus'}, {'code': 'FRIENDLY', 'name': 'FriendlyRide'}, {'code': 'LOCAL', 'name': 'LocalRide'}],
        'text': {'tagline': {'*': 'All', 'te': 'Telugu'}, 'unknownField': {'*': 'x'}},
        'showDevotional': false,
      });
      expect(b.text('tagline', 'te', tr), 'Telugu');
      expect(b.text('tagline', 'hi', tr), 'All');
      expect(b.text('devotional', 'en', tr), 'built-in:brand_devotional');
      expect(b.servicesLine, 'BookTheBus · FriendlyRide · LocalRide');
      expect(b.showDevotional, isFalse);
      expect(b.overrides.containsKey('unknownField'), isFalse);
    });

    test('device cache keeps only branding and splash', () {
      final raw = brandingCacheOf({'branding': {'appName': 'X'}, 'splash': {'enabled': false}, 'supportPhone': '999'});
      final back = decodeBrandingCache(raw)!;
      expect(back.keys, unorderedEquals(['branding', 'splash']));
      expect(AppConfig.fromJson(back).splash.enabled, isFalse);
      expect(decodeBrandingCache('not json'), isNull);
    });
  });

  group('JourneySplash widget', () {
    testWidgets('default English text, animation runs to the end and frees its resources', (tester) async {
      final s = await makeState(prefs: {'language': 'en'});
      await tester.pumpWidget(wrap(s, _splash()));
      await tester.pump(const Duration(milliseconds: 100));
      expect(find.byKey(const Key('splash_scene')), findsOneWidget);
      expect(tester.widget<CustomPaint>(find.byKey(const Key('splash_scene'))).painter, isA<RouteStarsPainter>());
      expect(_text(tester, 'splash_brand_name'), 'RideBooking');
      expect(_text(tester, 'splash_services'), 'BookTheBus · FriendlyRide · LocalRide');
      expect(_text(tester, 'splash_greeting'), 'Good morning!');
      expect(_text(tester, 'splash_tagline'), 'Every journey has a purpose.');
      expect(_text(tester, 'splash_devotional'), splashBlessingFor(0));
      expect(_text(tester, 'splash_journey_tagline'), 'YOUR JOURNEY. YOUR DESTINATION.');
      expect(_opacityOf(tester, 'splash_tagline'), lessThan(0.01)); // text comes after the logo glow
      await tester.pump(const Duration(milliseconds: 2600));
      expect(_opacityOf(tester, 'splash_tagline'), 1);
      // Leaving the splash (start-up finished) disposes the controller: no ticker or timer left behind.
      await tester.pumpWidget(const SizedBox());
      expect(tester.binding.transientCallbackCount, 0);
    });

    testWidgets('leaving early (fast start-up) does not wait for the animation', (tester) async {
      final s = await makeState(prefs: {'language': 'en'});
      await tester.pumpWidget(wrap(s, _splash()));
      await tester.pump(const Duration(milliseconds: 200));
      await tester.pumpWidget(wrap(s, const Text('home')));
      expect(find.text('home'), findsOneWidget);
      expect(tester.binding.transientCallbackCount, 0);
    });

    testWidgets('reduced motion shows the final layout at once', (tester) async {
      final s = await makeState(prefs: {'language': 'en'});
      await tester.pumpWidget(wrap(s, const MediaQuery(data: MediaQueryData(disableAnimations: true), child: Scaffold(body: JourneySplash()))));
      await tester.pump();
      expect(_opacityOf(tester, 'splash_tagline'), 1);
      expect(tester.binding.transientCallbackCount, 0);
    });

    testWidgets('English words in every app language; blessing follows the faith-quotes setting', (tester) async {
      final s = await makeState(prefs: {'language': 'te', 'faithQuotes': false});
      await tester.pumpWidget(wrap(s, _splash()));
      await tester.pump(const Duration(milliseconds: 3000));
      expect(_text(tester, 'splash_greeting'), 'Good morning!');
      expect(_text(tester, 'splash_tagline'), 'Every journey has a purpose.');
      expect(_text(tester, 'splash_devotional'), splashBlessingFor(0, includeFaith: false));
      await tester.pumpWidget(const SizedBox());
    });

    testWidgets('each start-up splash counts as one app open, so the next open shows the next blessing', (tester) async {
      final s = await makeState(prefs: {'language': 'en'});
      await tester.pumpWidget(wrap(s, _splash(countLaunch: true)));
      await tester.pump();
      expect(_text(tester, 'splash_devotional'), splashBlessingFor(0));
      expect(s.prefs.splashLaunches, 1);
      await tester.pumpWidget(const SizedBox());
      await tester.pumpWidget(wrap(s, _splash(countLaunch: true)));
      await tester.pump();
      expect(_text(tester, 'splash_devotional'), splashBlessingFor(1));
      expect(s.prefs.splashLaunches, 2);
      // The daily welcome repeats the line the start-up splash just showed and does not count.
      await tester.pumpWidget(const SizedBox());
      await tester.pumpWidget(wrap(s, _splash()));
      await tester.pump();
      expect(_text(tester, 'splash_devotional'), splashBlessingFor(1));
      expect(s.prefs.splashLaunches, 2);
      await tester.pumpWidget(const SizedBox());
    });

    testWidgets('the earlier road scene is still there when the server asks for it', (tester) async {
      final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
        if (r.url.path == '/api/public/app-config') {
          return http.Response(jsonEncode({'splash': {'scene': 'ROAD', 'enabled': false}}), 200,
              headers: {'content-type': 'application/json; charset=utf-8'});
        }
        return null;
      }));
      await s.loadConfig();
      await tester.pumpWidget(wrap(s, _splash()));
      await tester.pump();
      expect(tester.widget<CustomPaint>(find.byKey(const Key('splash_scene'))).painter, isA<JourneyPainter>());
      expect(_text(tester, 'splash_greeting'), 'Good morning!');
    });

    testWidgets('start-up splash waits for the route to come back to Pothavaram, even when start-up is quick', (tester) async {
      final s = await makeState(prefs: {'language': 'en', 'introLastShown': IntroPolicy.dayKey(DateTime.now())});
      s.ready = false;
      await tester.pumpWidget(wrap(s, const RootGate()));
      await tester.pump(const Duration(milliseconds: 500));
      s.ready = true; // start-up done after half a second
      s.notifyListeners();
      await tester.pump(const Duration(milliseconds: 1500));
      expect(find.byType(SplashScreen), findsOneWidget, reason: 'route still travelling at 2 s');
      expect(find.byType(LoginScreen), findsNothing);
      // The route clock starts on the splash's first frame (here the 500 ms pump): back at Pothavaram ~3.45 s later.
      var ms = 2000;
      while (find.byType(LoginScreen).evaluate().isEmpty && ms < 7000) {
        await tester.pump(const Duration(milliseconds: 100));
        ms += 100;
      }
      expect(ms, inInclusiveRange(3500, 4100), reason: 'login shown at $ms ms');
      expect(find.byType(SplashScreen), findsNothing);
      expect(find.byType(LoginScreen), findsOneWidget);
    });

    testWidgets('Skip on the start-up splash goes on at once', (tester) async {
      final s = await makeState(prefs: {'language': 'en', 'introLastShown': IntroPolicy.dayKey(DateTime.now())});
      s.ready = false;
      await tester.pumpWidget(wrap(s, const RootGate()));
      await tester.pump(const Duration(milliseconds: 300));
      s.ready = true;
      s.notifyListeners();
      await tester.pump(const Duration(milliseconds: 100));
      await tester.tap(find.byKey(const Key('splash_skip')));
      await tester.pump();
      expect(find.byType(LoginScreen), findsOneWidget);
      await tester.pump(const Duration(seconds: 7)); // the 6 s limit timer is cancelled, nothing left running
    });

    testWidgets('Super Admin splash words per time of day and blessings replace the built-in words', (tester) async {
      final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
        if (r.url.path == '/api/public/app-config') {
          return http.Response(jsonEncode({
            'splash': {
              'enabled': false,
              'text': {
                for (final p in ['morning', 'afternoon', 'evening', 'night']) p: {'greeting': 'Hello $p', 'line': 'Line $p'},
                'blessings': ['Travel safe'],
              },
            },
          }), 200, headers: {'content-type': 'application/json; charset=utf-8'});
        }
        return null;
      }));
      await s.loadConfig();
      const part = 'morning'; // _splash() uses a 7:30 am clock
      await tester.pumpWidget(wrap(s, _splash()));
      await tester.pump();
      expect(_text(tester, 'splash_greeting'), 'Hello $part');
      expect(_text(tester, 'splash_tagline'), 'Line $part');
      expect(_text(tester, 'splash_devotional'), 'Travel safe');
      expect(SplashConfig.fromJson({'text': {'night': {'line': ' '}}}).words[DayPart.night], (null, null));
      expect(const SplashConfig().blessingFor(3), isNull);
    });

    testWidgets('Super Admin text from app-config replaces the built-in text', (tester) async {
      final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
        if (r.url.path == '/api/public/app-config') {
          return http.Response(jsonEncode({
            'branding': {'appName': 'RideBooking', 'text': {'journeyTagline': {'*': 'SAFE ROADS. HAPPY HOMES.'}}, 'showDevotional': true},
            'splash': {'enabled': false},
          }), 200, headers: {'content-type': 'application/json; charset=utf-8'});
        }
        return null;
      }));
      await s.loadConfig();
      await tester.pumpWidget(wrap(s, _splash()));
      await tester.pump();
      expect(_text(tester, 'splash_journey_tagline'), 'SAFE ROADS. HAPPY HOMES.');
      expect(_opacityOf(tester, 'splash_journey_tagline'), 1); // animation switched off → final layout
      expect(s.prefs.brandingCache, contains('SAFE ROADS'));
    });
  });
}
