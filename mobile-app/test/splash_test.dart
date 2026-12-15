import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/branding.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/intro/journey_splash.dart';

import 'helpers.dart';

Widget _splash() => const Scaffold(body: JourneySplash());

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
      expect(SplashTimeline.text(4, 1.0), 1);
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
      expect(_text(tester, 'splash_brand_name'), 'RideBooking');
      expect(_text(tester, 'splash_services'), 'BookTheBus · FriendlyRide · LocalRide');
      expect(_text(tester, 'splash_tagline'), 'Every journey has a purpose.');
      expect(_text(tester, 'splash_devotional'), "May God's blessings travel with you.");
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

    testWidgets('Telugu built-in text; devotional line follows the faith-quotes setting', (tester) async {
      final s = await makeState(prefs: {'language': 'te', 'faithQuotes': false});
      await tester.pumpWidget(wrap(s, _splash()));
      await tester.pump(const Duration(milliseconds: 3000));
      expect(_text(tester, 'splash_tagline'), 'ప్రతి ప్రయాణానికి ఒక ఉద్దేశం ఉంది.');
      expect(find.byKey(const Key('splash_devotional')), findsNothing);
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
