import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/features/driver/driver_home_screen.dart';
import 'package:ridebokking/features/rides/ride_contact.dart';

import 'helpers.dart';

void main() {
  testWidgets('in-ride chat (driver side): shows messages, sends a quick reply, polls only new ones', (tester) async {
    final calls = <http.Request>[];
    var nextId = 2;
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (!r.url.path.startsWith('/api/driver/localride/rides/7/messages')) return null;
      calls.add(r);
      if (r.method == 'POST') {
        final text = (jsonDecode(r.body) as Map)['text'];
        return http.Response(jsonEncode({'id': nextId++, 'from': 'DRIVER', 'mine': true, 'text': text, 'at': '2026-12-17T10:00:00Z'}), 200,
            headers: {'content-type': 'application/json; charset=utf-8'});
      }
      final after = r.url.queryParameters['after'];
      final items = after == '0'
          ? [{'id': 1, 'from': 'CUSTOMER', 'mine': false, 'text': 'Near the gate', 'at': '2026-12-17T09:59:00Z'}]
          : <Map<String, Object>>[];
      return http.Response(jsonEncode({'items': items, 'canSend': true, 'rideStatus': 'ACCEPTED'}), 200,
          headers: {'content-type': 'application/json; charset=utf-8'});
    }));
    await tester.pumpWidget(wrap(s, const RideChatScreen(rideId: 7, name: 'Nissy', driverSide: true)));
    await tester.pumpAndSettle();
    expect(find.text('Near the gate'), findsOneWidget);
    expect(find.text('Nissy'), findsOneWidget);

    await tester.tap(find.text('I am on the way'));
    await tester.pumpAndSettle();
    expect(find.text('I am on the way'), findsNWidgets(2)); // chip + sent bubble
    final post = calls.firstWhere((r) => r.method == 'POST');
    expect(jsonDecode(post.body), {'text': 'I am on the way'});

    await tester.enterText(find.byKey(const Key('chat_input')), 'Blue bike');
    await tester.tap(find.byKey(const Key('chat_send')));
    await tester.pumpAndSettle();
    expect(find.text('Blue bike'), findsOneWidget);

    await tester.pump(const Duration(seconds: 3));
    await tester.pumpAndSettle();
    expect(calls.where((r) => r.method == 'GET').last.url.queryParameters['after'], '3');
    await tester.pumpWidget(const SizedBox()); // stop the poll timer
  });

  testWidgets('translated message shows in my language and can show the original', (tester) async {
    final s = await makeState(prefs: {'language': 'te'}, client: fakeServer((r) async {
      if (!r.url.path.startsWith('/api/driver/localride/rides/7/messages')) return null;
      final items = r.url.queryParameters['after'] == '0'
          ? [{'id': 1, 'from': 'CUSTOMER', 'mine': false, 'text': 'నేను పికప్ పాయింట్ దగ్గర ఉన్నాను', 'original': 'I am at the pickup point',
              'translated': true, 'at': '2026-12-17T09:59:00Z'}]
          : <Map<String, Object>>[];
      return http.Response(jsonEncode({'items': items, 'canSend': true, 'rideStatus': 'ACCEPTED', 'language': 'te'}), 200,
          headers: {'content-type': 'application/json; charset=utf-8'});
    }));
    await tester.pumpWidget(wrap(s, const RideChatScreen(rideId: 7, name: 'Nissy', driverSide: true)));
    await tester.pumpAndSettle();
    expect(find.text('నేను పికప్ పాయింట్ దగ్గర ఉన్నాను'), findsOneWidget);
    expect(find.text('అనువాదం · అసలు సందేశం చూపు'), findsOneWidget);
    await tester.tap(find.byKey(const Key('chat_orig_1')));
    await tester.pumpAndSettle();
    expect(find.text('I am at the pickup point'), findsOneWidget);
    expect(find.text('అనువాదం · అనువాదం చూపు'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('chat after the ride: history only, no input', (tester) async {
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (!r.url.path.startsWith('/api/localride/rides/7/messages')) return null;
      return http.Response(jsonEncode({'items': [], 'canSend': false, 'rideStatus': 'COMPLETED'}), 200);
    }));
    await tester.pumpWidget(wrap(s, const RideChatScreen(rideId: 7, name: 'Ravi', driverSide: false)));
    await tester.pumpAndSettle();
    expect(find.text('Chat is available only during the ride.'), findsOneWidget);
    expect(find.byKey(const Key('chat_input')), findsNothing);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('driver current trip shows pickup, drop, navigate, call and chat', (tester) async {
    tester.view.physicalSize = const Size(1080, 4000);
    tester.view.devicePixelRatio = 2.0;
    addTearDown(tester.view.reset);
    final view = {
      'profile': {'status': 'APPROVED', 'online': false, 'ratingAvg': 0, 'ratingCount': 0, 'settlementCycle': 'WEEKLY'},
    };
    final current = {
      'ride': {
        'id': 7, 'rideRef': 'LR8BLFHJWS', 'status': 'STARTED', 'vehicleType': 'BIKE', 'estFare': 33, 'paymentMethod': 'UPI',
        'pickupLat': 17.50, 'pickupLng': 78.50, 'pickupAddress': 'Macha Bolarum', 'dropLat': 17.49, 'dropLng': 78.51, 'dropAddress': 'Alwal',
      },
      'person': {'name': 'Nissy', 'userId': 5, 'phone': '9000000001'},
    };
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path == '/api/driver/localride/current') return http.Response(jsonEncode(current), 200);
      if (r.url.path == '/api/driver/online/check') return http.Response(jsonEncode({'problems': []}), 200);
      return null;
    }));
    await tester.pumpWidget(wrap(s, Scaffold(body: DriverDashboard(view: view, reload: () async {}))));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 500));
    expect(find.text('Macha Bolarum'), findsOneWidget);
    expect(find.text('Alwal'), findsOneWidget);
    expect(find.text('Navigate to drop'), findsOneWidget);
    expect(find.byKey(const Key('ride_call')), findsOneWidget);
    expect(find.byKey(const Key('ride_chat')), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });
}
