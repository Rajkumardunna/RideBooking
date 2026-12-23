import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/features/driver/driver_home_screen.dart';
import 'package:ridebokking/features/driver/ride_ring.dart';

import 'helpers.dart';

const _channel = MethodChannel('ridebokking/ride_ring');

http.Response _json(Object o, [int code = 200]) =>
    http.Response(jsonEncode(o), code, headers: {'content-type': 'application/json; charset=utf-8'});

void main() {
  late List<MethodCall> ring;
  late List<String> missing;
  Map<String, Object>? offer;
  late http.Response? Function() onAnswer;
  final answers = <String>[];

  List<MethodCall> calls(String m) => ring.where((c) => c.method == m).toList();

  setUp(() {
    ring = [];
    missing = [];
    answers.clear();
    offer = null;
    onAnswer = () => _json({'ok': true});
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(_channel, (c) async {
      ring.add(c);
      return c.method == 'prepare' ? missing : null;
    });
  });

  Map<String, Object> request(int id, {int left = 30, Map<String, Object>? tone}) => {
        'offerId': id,
        // The phone's clock is wrong by a day: only secondsLeft may count.
        'expiresAt': DateTime.now().subtract(const Duration(days: 1)).toUtc().toIso8601String(),
        'secondsLeft': left,
        'timeoutSeconds': 30,
        'estFare': 80,
        'distanceToPickupKm': 1.2,
        'estDistanceKm': 4,
        'paymentMethod': 'CASH',
        'pickup': {'address': 'Pothavaram'},
        'drop': {'address': 'Bus stand'},
        'ring': tone ?? {'tone': 'DIGITAL_RING', 'volume': 'RING', 'vibrate': false, 'fullScreen': true},
      };

  Future<void> open(WidgetTester tester) async {
    tester.view.physicalSize = const Size(1200, 3000);
    addTearDown(tester.view.reset);
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      final p = r.url.path;
      if (p == '/api/driver/localride/current') return _json({});
      if (p == '/api/driver/localride/offer') return _json(offer ?? {});
      if (p == '/api/driver/online/check') {
        return _json({'canGoOnline': true, 'problems': [], 'ring': {'tone': 'DIGITAL_RING', 'volume': 'ALARM', 'vibrate': true, 'fullScreen': true}});
      }
      if (p.startsWith('/api/driver/localride/offers/')) {
        answers.add(p);
        final res = onAnswer();
        if (res == null) throw http.ClientException('no network');
        return res;
      }
      return null;
    }));
    await tester.pumpWidget(wrap(
        s,
        Scaffold(
            body: DriverDashboard(
                view: const {'profile': {'online': true, 'ratingAvg': 5, 'ratingCount': 1}}, reload: () async {}))));
    await tester.pump(const Duration(milliseconds: 100));
    await tester.pump(const Duration(milliseconds: 100));
  }

  /// One poll (every 3 seconds) and its answers.
  Future<void> poll(WidgetTester tester) async {
    await tester.pump(const Duration(seconds: 3));
    await tester.pump(const Duration(milliseconds: 50));
    await tester.pump(const Duration(milliseconds: 50));
  }

  Future<void> close(WidgetTester tester) => tester.pumpWidget(const SizedBox());

  testWidgets('a request rings once, with the Admin settings and the seconds left, until it is accepted', (tester) async {
    await open(tester);
    expect(calls('start'), isEmpty);
    offer = request(5);
    await poll(tester);
    await poll(tester);
    final start = calls('start').single.arguments as Map;
    expect(start['tone'], 'DIGITAL_RING');
    expect(start['volume'], 'RING');
    expect(start['vibrate'], false);
    expect(start['fullScreen'], true);
    expect(start['seconds'], inInclusiveRange(28, 30));
    expect(start['text'], contains('Pothavaram'));
    expect(calls('stop'), isEmpty);

    // Accept: silent at once, and not again even if the server still shows the request.
    await tester.tap(find.text('Accept'));
    await tester.pump(const Duration(milliseconds: 50));
    expect(answers, ['/api/driver/localride/offers/5/accept']);
    expect(calls('stop'), hasLength(1));
    await poll(tester);
    expect(calls('start'), hasLength(1));

    // The next customer rings again.
    offer = request(6);
    await poll(tester);
    expect(calls('start'), hasLength(2));
    await close(tester);
    expect(ring.last.method, 'stop');
  });

  testWidgets('reject stops the ring; a request that is gone stops it too', (tester) async {
    await open(tester);
    offer = request(7);
    await poll(tester);
    await tester.tap(find.text('Reject'));
    await tester.pump(const Duration(milliseconds: 50));
    expect(calls('stop'), hasLength(1));
    offer = request(8);
    await poll(tester);
    expect(calls('start'), hasLength(2));
    offer = null; // customer cancelled
    await poll(tester);
    expect(calls('stop'), hasLength(2));
    await close(tester);
  });

  testWidgets('time over: silent, and an old request still on the server does not ring again', (tester) async {
    await open(tester);
    offer = request(9, left: 0);
    await poll(tester);
    await poll(tester);
    expect(calls('start'), isEmpty);
    await close(tester);
  });

  testWidgets('no network on accept: the request is still open, so it rings again', (tester) async {
    await open(tester);
    offer = request(10);
    await poll(tester);
    onAnswer = () => null;
    await tester.tap(find.text('Accept'));
    await tester.pump(const Duration(milliseconds: 50));
    expect(calls('stop'), hasLength(1));
    await poll(tester);
    expect(calls('start'), hasLength(2));
    await close(tester);
  });

  testWidgets('another page is open: the driver gets a way back to the request', (tester) async {
    await open(tester);
    tester.state<NavigatorState>(find.byType(Navigator).first)
        .push(MaterialPageRoute<void>(builder: (_) => const Scaffold(body: Text('Earnings page'))));
    await tester.pump();
    await tester.pump(const Duration(seconds: 1));
    offer = request(11);
    await poll(tester);
    await tester.pump(const Duration(seconds: 1));
    expect(calls('start'), hasLength(1));
    await tester.tap(find.text('View request'));
    await tester.pump();
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('Earnings page'), findsNothing);
    expect(find.text('Accept'), findsOneWidget);
    await close(tester);
  });

  testWidgets('phone settings that silence requests are shown with an Allow button; test ring uses the Admin ringtone', (tester) async {
    missing = ['battery'];
    await open(tester);
    expect((calls('prepare').last.arguments as Map)['tone'], 'DIGITAL_RING');
    await tester.tap(find.byKey(const Key('ring_allow_battery')));
    expect((calls('openSettings').single.arguments as Map)['kind'], 'battery');

    await tester.tap(find.byKey(const Key('test_ring')));
    await tester.pump(const Duration(seconds: 4));
    expect(calls('start'), isEmpty);
    await tester.pump(const Duration(seconds: 2));
    final start = calls('start').single.arguments as Map;
    expect(start['tone'], 'DIGITAL_RING');
    expect(start['seconds'], 10);
    await tester.tap(find.byKey(const Key('test_ring')));
    await tester.pump();
    expect(calls('stop'), hasLength(1));
    await close(tester);
  });

  testWidgets('a ringtone uploaded in Admin: downloaded once; the bell rings until the phone has it', (tester) async {
    final downloads = <String>[];
    final old = RideRing.download;
    addTearDown(() => RideRing.download = old);
    var online = false;
    RideRing.download = (url) async {
      downloads.add(url);
      if (!online) throw http.ClientException('no network');
      return '/cache/own.mp3';
    };
    const own = {'tone': 'CUSTOM_4', 'url': '/api/public/ringtones/abc.mp3', 'volume': 'ALARM', 'vibrate': true, 'fullScreen': true};
    await open(tester);
    offer = request(21, tone: own);
    await poll(tester);
    expect((calls('start').last.arguments as Map).containsKey('file'), isFalse);
    expect(downloads, ['http://test/api/public/ringtones/abc.mp3']);
    online = true;
    offer = request(22, tone: own);
    await poll(tester);
    offer = request(23, tone: own);
    await poll(tester);
    offer = request(24, tone: own);
    await poll(tester);
    expect((calls('start').last.arguments as Map)['file'], '/cache/own.mp3');
    expect(downloads, hasLength(2)); // failed once, then kept
    await close(tester);
  });
}
