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

    test('vehicles leave one after another and all arrive', () {
      const line = SplashTimeline(4);
      final starts = [for (var i = 0; i < 4; i++) line.start(i)];
      for (var i = 1; i < 4; i++) {
        expect(starts[i], greaterThan(starts[i - 1]));
      }
      expect(starts.first, closeTo(0.13, 1e-9));
      expect(starts.last, closeTo(0.47, 1e-9));
      expect(line.progress(0, 0.1), 0);
      expect(line.progress(3, 1.0), 1);
      expect(SplashTimeline.text(4, 1.0), 1);
    });

    test('every route starts at the logo and ends in a different part of the screen', () {
      const size = Size(400, 800);
      const centre = Offset(200, 272);
      final ends = <Offset>[];
      for (var i = 0; i < 4; i++) {
        final m = splashRoute(i, 4, size, centre).computeMetrics().first;
        expect(m.getTangentForOffset(0)!.position, centre);
        ends.add(m.getTangentForOffset(m.length)!.position);
      }
      expect(ends.map((e) => (e.dx > 200, e.dy > 400)).toSet(), hasLength(4));
    });
  });

  group('branding text', () {
    String tr(String k) => 'built-in:$k';

    test('language override, then all-language override, then the built-in translation', () {
      final b = BrandingConfig.fromJson({
        'appName': 'RideBokking',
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
      expect(_text(tester, 'splash_brand_name'), 'RideBokking');
      expect(_text(tester, 'splash_services'), 'BookTheBus · FriendlyRide · LocalRide');
      expect(_text(tester, 'splash_tagline'), 'Every journey has a purpose.');
      expect(_text(tester, 'splash_devotional'), "May God's blessings travel with you.");
      expect(_text(tester, 'splash_journey_tagline'), 'YOUR JOURNEY. YOUR DESTINATION.');
      expect(_opacityOf(tester, 'splash_tagline'), lessThan(0.01)); // text comes after the vehicles leave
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
            'branding': {'appName': 'RideBokking', 'text': {'journeyTagline': {'*': 'SAFE ROADS. HAPPY HOMES.'}}, 'showDevotional': true},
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
