import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/features/rides/ride_common.dart';

import 'helpers.dart';

void main() {
  Future<List<http.Request>> open(WidgetTester tester, {required bool keepBlock}) async {
    final calls = <http.Request>[];
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      calls.add(r);
      if (r.url.path.startsWith('/api/safety/')) return http.Response(jsonEncode({'id': 1}), 200);
      return null;
    }));
    await tester.pumpWidget(wrap(s, Builder(builder: (context) => Scaffold(body: TextButton(
      onPressed: () => reportUser(context, userId: 42, rideType: 'LOCAL_RIDE', rideId: 9),
      child: const Text('go'),
    )))));
    await tester.pumpAndSettle();
    await tester.tap(find.text('go'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Unsafe driving'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Harassment').last);
    await tester.pumpAndSettle();
    if (!keepBlock) {
      await tester.tap(find.byType(Checkbox));
      await tester.pumpAndSettle();
    }
    await tester.tap(find.text('Submit'));
    await tester.pumpAndSettle();
    return calls.where((r) => r.url.path.startsWith('/api/safety/')).toList();
  }

  testWidgets('report and block sends both requests with the chosen reason', (tester) async {
    final calls = await open(tester, keepBlock: true);
    expect(calls.map((r) => r.url.path), ['/api/safety/reports', '/api/safety/blocks']);
    expect(jsonDecode(calls[0].body), {'reportedUserId': 42, 'rideType': 'LOCAL_RIDE', 'rideId': 9, 'reason': 'HARASSMENT'});
    expect(jsonDecode(calls[1].body), {'userId': 42, 'reason': 'HARASSMENT'});
    expect(find.text('Reported and blocked. You will not be matched with this person again.'), findsOneWidget);
  });

  testWidgets('report without blocking sends only the report', (tester) async {
    final calls = await open(tester, keepBlock: false);
    expect(calls.map((r) => r.url.path), ['/api/safety/reports']);
  });
}
