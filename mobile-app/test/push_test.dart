import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:ridebokking/core/push.dart';

import 'helpers.dart';

class _Fixed implements PushTokenSource {
  const _Fixed(this.value);
  final String? value;
  @override
  Future<String?> token() async => value;
}

void main() {
  test('no Firebase in this build: nothing is sent', () async {
    final calls = <http.Request>[];
    final s = await makeState(client: fakeServer((r) async { calls.add(r); return null; }));
    expect(await registerPushToken(s.api), isFalse);
    expect(calls, isEmpty);
  });

  test('a token from a configured source is registered for this login', () async {
    final calls = <http.Request>[];
    final s = await makeState(client: fakeServer((r) async { calls.add(r); return http.Response('{"ok":true}', 200); }));
    expect(await registerPushToken(s.api, source: const _Fixed('tok-1')), isTrue);
    expect(calls.single.url.path, '/api/me/push-token');
    expect(jsonDecode(calls.single.body), {'token': 'tok-1'});
  });

  test('server errors never break sign-in', () async {
    final s = await makeState(client: fakeServer((r) async => http.Response('{}', 500)));
    expect(await registerPushToken(s.api, source: const _Fixed('tok-2')), isFalse);
  });

  test('without the RB_FIREBASE_* build values push stays off and nothing starts', () async {
    expect(firebaseConfigured, isFalse);
    var called = false;
    expect(await initPush(onToken: () async => called = true), isFalse);
    expect(called, isFalse);
  });
}
