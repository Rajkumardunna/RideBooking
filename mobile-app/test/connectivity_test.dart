import 'dart:async';
import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/app.dart';
import 'package:ridebokking/core/api_client.dart';
import 'package:ridebokking/core/app_state.dart';
import 'package:ridebokking/core/prefs.dart';
import 'package:ridebokking/core/token_store.dart';
import 'package:ridebokking/features/auth/login_screen.dart';
import 'package:ridebokking/features/bus/bus_search_screen.dart';
import 'package:ridebokking/features/home/home_shell.dart';
import 'package:ridebokking/features/intro/intro_screen.dart';

import 'helpers.dart';

/// A server that never answers (for example a hosted server that is still waking up).
http.Client hangingServer() => fakeServer((r) => Completer<http.Response?>().future);

/// A server that cannot be reached at all (no network, wrong address).
http.Client downServer() => fakeServer((r) async => throw Exception('connection refused'));

http.Response json(Object body, [int status = 200]) =>
    http.Response(jsonEncode(body), status, headers: {'content-type': 'application/json; charset=utf-8'});

const me = {'id': 7, 'phone': '9000000020', 'fullName': 'Asha', 'roles': ['CUSTOMER']};

Future<AppState> startingState(http.Client client, {bool signedIn = false}) async {
  final s = await makeState(prefs: {'language': 'en'}, client: client)..ready = false;
  if (signedIn) await (s.tokens as MemoryTokenStore).save('a', 'r');
  return s;
}

void main() {
  group('start-up never waits forever', () {
    testWidgets('no answer from the server: the app opens after the optional wait, with built-in settings', (tester) async {
      final s = await startingState(hangingServer());
      unawaited(s.init());
      await tester.pump(AppState.optionalStartupWait - const Duration(seconds: 1));
      expect(s.ready, isFalse);
      await tester.pump(const Duration(seconds: 2));
      expect(s.ready, isTrue);
      expect(s.sessionCheckFailed, isFalse);
      expect(s.config.supportPhone, isNull); // built-in defaults
      await tester.pump(const Duration(seconds: 120)); // let the background requests time out
    });

    testWidgets('server down: opens at once (no long spinner)', (tester) async {
      final s = await startingState(downServer());
      unawaited(s.init());
      await tester.pump(const Duration(seconds: 3)); // one automatic retry of each read
      expect(s.ready, isTrue);
      await tester.pump(const Duration(seconds: 120));
    });

    testWidgets('signed in but the server does not answer: Try again screen, sign-in kept, then recovers', (tester) async {
      var online = false;
      final s = await startingState(fakeServer((r) async {
        if (!online) return Completer<http.Response?>().future;
        if (r.url.path == '/api/me') return json(me);
        return null;
      }), signedIn: true);
      await tester.pumpWidget(wrap(s, const RootGate()));
      unawaited(s.init());
      await tester.pump(AppState.optionalStartupWait + AppState.sessionRestoreWait + const Duration(seconds: 1));
      expect(s.ready, isTrue);
      expect(s.sessionCheckFailed, isTrue);
      expect(await s.tokens.access(), 'a'); // not logged out
      await tester.pump();
      expect(find.byKey(const Key('startup_problem')), findsOneWidget);
      expect(find.byType(SplashScreen), findsNothing);

      online = true;
      await tester.tap(find.byKey(const Key('startup_retry')));
      await tester.pump(const Duration(seconds: 1));
      await tester.pump(const Duration(seconds: 1));
      expect(s.sessionCheckFailed, isFalse);
      expect(s.loggedIn, isTrue);
      await tester.pump(const Duration(seconds: 1));
      expect(find.byKey(const Key('startup_problem')), findsNothing);
      expect(find.byType(SplashScreen), findsNothing);
      await tester.pumpWidget(const SizedBox());
      await tester.pump(const Duration(seconds: 120));
    });

    testWidgets('signed in and the server says the sign-in is no longer valid: tokens cleared, login shown', (tester) async {
      final s = await startingState(fakeServer((r) async => r.url.path == '/api/me'
          ? json({'code': 'UNAUTHORIZED', 'message': 'no'}, 401)
          : null), signedIn: true);
      unawaited(s.init());
      await tester.pump(const Duration(seconds: 2));
      expect(s.ready, isTrue);
      expect(s.sessionCheckFailed, isFalse);
      expect(await s.tokens.access(), isNull);
      await tester.pump(const Duration(seconds: 120));
    });

    testWidgets('slow server (answers after 10 s): the app does not wait for it; settings arrive later', (tester) async {
      final s = await startingState(fakeServer((r) async {
        await Future<void>.delayed(const Duration(seconds: 10));
        if (r.url.path == '/api/public/app-config') return json({'appName': 'RideBooking', 'supportPhone': '1800'});
        return null;
      }));
      unawaited(s.init());
      await tester.pump(AppState.optionalStartupWait + const Duration(milliseconds: 100));
      expect(s.ready, isTrue);
      await tester.pump(const Duration(seconds: 6));
      expect(s.config.supportPhone, '1800');
      await tester.pump(const Duration(seconds: 120));
    });
  });

  group('Skip on the splash does not wait for the server', () {
    Future<void> openAndSkip(WidgetTester tester, AppState s) async {
      await tester.pumpWidget(wrap(s, const RootGate()));
      unawaited(s.init());
      await tester.pump(const Duration(milliseconds: 500));
      expect(s.ready, isFalse);
      expect(find.byType(SplashScreen), findsOneWidget);
      await tester.tap(find.byKey(const Key('splash_skip')));
      await tester.pump(const Duration(milliseconds: 50));
      await tester.pump(const Duration(milliseconds: 50));
      expect(find.byType(SplashScreen), findsNothing);
      expect(find.byType(IntroScreen), findsNothing); // the welcome looks the same: not after Skip
    }

    Future<void> close(WidgetTester tester) async {
      await tester.pumpWidget(const SizedBox());
      await tester.pump(const Duration(seconds: 120));
    }

    testWidgets('signed out, server asleep: login at once', (tester) async {
      final s = await startingState(hangingServer());
      await openAndSkip(tester, s);
      expect(find.byType(LoginScreen), findsOneWidget);
      await close(tester);
    });

    testWidgets('tapping anywhere works like Skip', (tester) async {
      final s = await startingState(hangingServer());
      await tester.pumpWidget(wrap(s, const RootGate()));
      unawaited(s.init());
      await tester.pump(const Duration(milliseconds: 500));
      await tester.tapAt(const Offset(200, 400));
      await tester.pump(const Duration(milliseconds: 50));
      await tester.pump(const Duration(milliseconds: 50));
      expect(find.byType(LoginScreen), findsOneWidget);
      await close(tester);
    });

    testWidgets('signed in, server asleep: home at once with the saved profile, and it stays open', (tester) async {
      final s = await startingState(hangingServer(), signedIn: true);
      await s.tokens.saveProfile(jsonEncode(me));
      await openAndSkip(tester, s);
      expect(find.byType(HomeShell), findsOneWidget);
      expect(s.user!.fullName, 'Asha');
      await tester.pump(const Duration(seconds: 30)); // the background check gave up
      expect(find.byType(HomeShell), findsOneWidget);
      expect(await s.tokens.access(), 'a');
      await close(tester);
    });

    testWidgets('signed in, no saved profile yet: leaves the splash, then home when the server answers', (tester) async {
      final answer = Completer<http.Response?>();
      final s = await startingState(
          fakeServer((r) => r.url.path == '/api/me' ? answer.future : Completer<http.Response?>().future), signedIn: true);
      await openAndSkip(tester, s);
      expect(find.byKey(const Key('startup_waiting')), findsOneWidget);
      answer.complete(json(me));
      await tester.pump(const Duration(milliseconds: 50));
      await tester.pump(const Duration(milliseconds: 50));
      expect(find.byType(HomeShell), findsOneWidget);
      expect(await s.tokens.profile(), contains('Asha')); // next time Skip opens home at once
      await close(tester);
    });

    testWidgets('saved sign-in turns out invalid after Skip: back to login, profile removed', (tester) async {
      final answer = Completer<http.Response?>();
      final s = await startingState(
          fakeServer((r) => switch (r.url.path) {
                '/api/me' => answer.future,
                '/api/auth/refresh' => Future.value(json({}, 401)),
                _ => Completer<http.Response?>().future,
              }),
          signedIn: true);
      await s.tokens.saveProfile(jsonEncode(me));
      await openAndSkip(tester, s);
      expect(find.byType(HomeShell), findsOneWidget);
      answer.complete(json({'code': 'UNAUTHORIZED', 'message': 'no'}, 401));
      await tester.pump(const Duration(milliseconds: 50));
      await tester.pump(const Duration(milliseconds: 50));
      expect(find.byType(LoginScreen), findsOneWidget);
      expect(await s.tokens.profile(), isNull);
      await close(tester);
    });

    testWidgets('signing out before the background check ends is not undone by it', (tester) async {
      final answer = Completer<http.Response?>();
      final s = await startingState(
          fakeServer((r) => switch (r.url.path) {
                '/api/me' => answer.future,
                '/api/auth/logout' => Future.value(json({})),
                _ => Completer<http.Response?>().future,
              }),
          signedIn: true);
      await s.tokens.saveProfile(jsonEncode(me));
      await openAndSkip(tester, s);
      unawaited(s.logout());
      await tester.pump(const Duration(milliseconds: 50));
      answer.complete(json(me));
      await tester.pump(const Duration(milliseconds: 50));
      expect(s.loggedIn, isFalse);
      expect(await s.tokens.profile(), isNull);
      await close(tester);
    });
  });

  group('network errors', () {
    test('a read with no answer is tried once more; a write never is', () async {
      var calls = 0;
      final api = ApiClient(baseUrl: () => 'http://t', tokens: MemoryTokenStore(), retryDelay: Duration.zero,
          client: fakeServer((r) async {
            calls++;
            if (calls == 1) throw Exception('reset');
            return json([1]);
          }));
      expect(await api.get('/api/public/bus/popular-routes', auth: false), [1]);
      expect(calls, 2);
      calls = 0;
      final post = ApiClient(baseUrl: () => 'http://t', tokens: MemoryTokenStore(), retryDelay: Duration.zero,
          client: fakeServer((r) async {
            calls++;
            throw Exception('reset');
          }));
      await expectLater(post.post('/api/bus/bookings', {}), throwsA(isA<ApiException>()));
      expect(calls, 1);
    });

    test('too slow is reported as a timeout (its own message), not as "no internet"', () async {
      final api = ApiClient(baseUrl: () => 'http://t', tokens: MemoryTokenStore(), timeout: const Duration(milliseconds: 50),
          retryDelay: Duration.zero, client: fakeServer((r) => Completer<http.Response?>().future));
      await expectLater(api.get('/x'), throwsA(isA<ApiException>().having((e) => e.isTimeout, 'isTimeout', isTrue)));
    });

    testWidgets('BookTheBus with the server down shows a clear message and Retry, then loads', (tester) async {
      var down = true;
      final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
        if (down) throw Exception('connection refused');
        if (r.url.path == '/api/public/bus/popular-routes') {
          return json([{'fromCityId': 1, 'fromCity': 'Hyderabad', 'toCityId': 2, 'toCity': 'Vijayawada', 'trips': 3}]);
        }
        if (r.url.path == '/api/public/cities') return json([{'id': 1, 'name': 'Hyderabad'}, {'id': 2, 'name': 'Vijayawada'}]);
        return json([]);
      }));
      await tester.binding.setSurfaceSize(const Size(500, 1600));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      await tester.pumpWidget(wrap(s, const BusSearchScreen()));
      await tester.pump(const Duration(seconds: 3));
      await tester.pumpAndSettle();
      expect(find.text('Cannot reach the server. Check your internet connection and try again.'), findsWidgets);
      down = false;
      // Popular routes has its own Retry (the first one on the screen).
      await tester.tap(find.text('Retry').first);
      await tester.pump(const Duration(seconds: 1));
      await tester.pump(const Duration(seconds: 1));
      expect(find.textContaining('Vijayawada'), findsWidgets);
    });
  });

  test('a built-in HTTPS server address always wins over an old saved address', () {
    expect(Prefs.resolveServerUrl(saved: 'http://192.168.1.5:8080', builtIn: 'https://dev.example.com'), 'https://dev.example.com');
    expect(Prefs.resolveServerUrl(saved: null, builtIn: 'https://dev.example.com'), 'https://dev.example.com');
    // Local builds (no built-in HTTPS server) keep the address typed in Server settings.
    expect(Prefs.resolveServerUrl(saved: 'http://192.168.1.5:8080', builtIn: 'http://10.0.2.2:8080'), 'http://192.168.1.5:8080');
    expect(Prefs.resolveServerUrl(saved: null, builtIn: 'http://10.0.2.2:8080'), 'http://10.0.2.2:8080');
  });
}
