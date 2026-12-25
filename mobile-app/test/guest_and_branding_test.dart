import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/auth/login_screen.dart';
import 'package:ridebokking/features/profile/profile_screen.dart' show ProfileScreen, staffPortalUrl;
import 'package:ridebokking/ui/auth_gate.dart';

import 'helpers.dart';

/// Words that mark a build or server environment. Customers must never see them.
final _envWords = RegExp(r'\b(DEV|TEST|TESTING|Testing|Test|Sandbox|SANDBOX)\b|టెస్టింగ్|టెస్ట్|टेस्टिंग|टेस्ट');

void main() {
  test('no translated text shows an environment label (en, te, hi)', () {
    for (final lang in ['en', 'te', 'hi']) {
      final map = jsonDecode(File('assets/l10n/app_$lang.arb').readAsStringSync()) as Map<String, dynamic>;
      for (final e in map.entries) {
        if (e.value is! String) continue;
        expect(_envWords.hasMatch(e.value as String), isFalse, reason: '$lang ${e.key}: ${e.value}');
      }
    }
  });

  test('launcher name is exactly RideBooking; application id unchanged', () {
    final manifest = File('android/app/src/main/AndroidManifest.xml').readAsStringSync();
    expect(manifest, contains('android:label="RideBooking"'));
    final gradle = File('android/app/build.gradle.kts').existsSync()
        ? File('android/app/build.gradle.kts').readAsStringSync()
        : File('android/app/build.gradle').readAsStringSync();
    expect(gradle, contains('com.ridebokking.test'));
    final plist = File('ios/Runner/Info.plist').readAsStringSync();
    expect(plist, contains('<string>RideBooking</string>'));
  });

  testWidgets('About shows the developer line set in Admin, and hides it when it is off', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    Future<void> open(String credit) async {
      s.config = AppConfig.fromJson({'developerCredit': credit});
      await tester.pumpWidget(wrap(s, Builder(builder: (c) => TextButton(onPressed: () => ProfileScreen.showAbout(c), child: const Text('open')))));
      await tester.pumpAndSettle();
      await tester.tap(find.text('open'));
      await tester.pumpAndSettle();
    }

    await open('Made by Nissy');
    expect(find.text('Made by Nissy'), findsOneWidget);
    await tester.tap(find.text('OK'));
    await tester.pumpAndSettle();
    await open('');
    expect(find.textContaining('Version'), findsOneWidget);
    expect(find.text('Made by Nissy'), findsNothing);
    expect(find.textContaining('Developed by'), findsNothing);
  });

  testWidgets('login offers password, OTP, forgot password, create account and Continue as Guest, with no env labels',
      (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    await tester.pumpWidget(wrap(s, const LoginScreen()));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('login_password')), findsOneWidget);
    expect(find.text('Forgot password?'), findsOneWidget);
    expect(find.text('Create account'), findsOneWidget);
    expect(find.text('Continue as Guest'), findsOneWidget);
    for (final w in tester.widgetList<Text>(find.byType(Text))) {
      final text = w.data ?? w.textSpan?.toPlainText() ?? '';
      expect(_envWords.hasMatch(text), isFalse, reason: text);
    }
  });

  testWidgets('guest: protected action asks to sign in, then continues after a successful sign-in', (tester) async {
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path == '/api/auth/login') {
        return http.Response(
            jsonEncode({
              'accessToken': 'a',
              'refreshToken': 'r',
              'user': {'id': 7, 'phone': '9000000020', 'fullName': 'Asha', 'roles': ['CUSTOMER']},
            }),
            200,
            headers: {'content-type': 'application/json'});
      }
      return null;
    }));
    await s.enterGuest();
    var booked = 0;
    await tester.pumpWidget(wrap(
        s,
        Builder(
            builder: (c) => Scaffold(
                body: Center(
                    child: TextButton(
                        onPressed: () async {
                          if (await requireLogin(c, reasonKey: 'signin_reason_book')) booked++;
                        },
                        child: const Text('Book now')))))));
    await tester.pumpAndSettle();

    // Guest dismisses the sheet: nothing is booked.
    await tester.tap(find.text('Book now'));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('sheet_signin')), findsOneWidget);
    await tester.tap(find.text('Keep exploring'));
    await tester.pumpAndSettle();
    expect(booked, 0);

    // Guest signs in: the booking continues without starting over.
    await tester.tap(find.text('Book now'));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('sheet_signin')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('login_phone')), '9000000020');
    await tester.enterText(find.byKey(const Key('login_password')), 'Passw0rd!');
    await tester.ensureVisible(find.byKey(const Key('login_submit')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('login_submit')));
    await tester.pumpAndSettle();
    expect(s.loggedIn, isTrue);
    expect(s.guest, isFalse);
    expect(booked, 1);
    expect(find.byType(LoginScreen), findsNothing);
  });

  test('staff portal link: one Admin Portal for every admin role, hosted https portal from the server, local http fallback, nothing for customers', () {
    final hosted = AppConfig.fromJson({
      'portals': {'admin': 'https://admin.example.com', 'operator': 'https://operator.example.com'},
    });
    expect(staffPortalUrl({'SUPER_ADMIN'}, hosted, 'https://api.example.com'), 'https://admin.example.com');
    expect(staffPortalUrl({'CITY_ADMIN'}, hosted, 'https://api.example.com'), 'https://admin.example.com');
    expect(staffPortalUrl({'SUPPORT_ADMIN'}, hosted, 'https://api.example.com'), 'https://admin.example.com');
    expect(staffPortalUrl({'OPERATOR'}, hosted, 'https://api.example.com'), 'https://operator.example.com');
    expect(staffPortalUrl({'CUSTOMER'}, hosted, 'https://api.example.com'), isNull);

    final none = AppConfig.fromJson({});
    // Hosted server without portal addresses: no guessed (and wrong) http link.
    expect(staffPortalUrl({'SUPER_ADMIN'}, none, 'https://api.example.com'), isNull);
    // Local network server: the portal runs beside it.
    expect(staffPortalUrl({'SUPER_ADMIN'}, none, 'http://192.168.1.5:8080'), 'http://192.168.1.5:5173');
  });
}
