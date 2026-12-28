import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:ridebokking/core/api_client.dart';
import 'package:ridebokking/core/format.dart';
import 'package:ridebokking/core/intro_policy.dart';
import 'package:ridebokking/core/journey_quotes.dart';
import 'package:ridebokking/core/l10n.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/core/token_store.dart';
import 'package:ridebokking/features/bus/seat_rules.dart';
import 'package:material_ui/material_ui.dart' show Locale;

import 'helpers.dart';

BusSeat seat(String n, {String status = 'AVAILABLE', bool mine = false, bool ladies = false, double price = 500}) => BusSeat(
    number: n,
    deck: 'LOWER',
    row: 0,
    col: 0,
    type: 'SEATER',
    position: 'WINDOW',
    ladiesOnly: ladies,
    status: status,
    lockedByMe: mine,
    price: price);

void main() {
  group('Fmt', () {
    test('money in rupees with Indian grouping', () {
      expect(Fmt.money(150000), '₹1,50,000');
      expect(Fmt.money(99.5), '₹99.50');
      expect(Fmt.money(null), '₹0');
    });
    test('duration', () {
      expect(Fmt.duration(45), '45m');
      expect(Fmt.duration(120), '2h');
      expect(Fmt.duration(375), '6h 15m');
      expect(Fmt.duration(0), '-');
    });
    test('phone rule matches backend', () {
      expect(Fmt.validPhone('9000000020'), isTrue);
      expect(Fmt.validPhone('5000000020'), isFalse);
      expect(Fmt.validPhone('900000002'), isFalse);
      expect(Fmt.maskPhone('9000000020'), '90******20');
    });
    test('server times are shown in Indian time on every phone, picked dates stay as they are', () {
      expect(Fmt.time(toDate('2026-12-28T18:45:00Z')), '00:15');
      expect(Fmt.dateTime(toDate('2026-12-28T18:45:00Z')), '29 Dec, 00:15');
      expect(Fmt.date(toDate('2026-12-28')), '28 Dec 2026');
      expect(Fmt.time(DateTime(2026, 12, 28, 9, 30)), '09:30');
      expect(Fmt.istToUtc(DateTime(2026, 12, 29, 0, 15)), DateTime.utc(2026, 12, 28, 18, 45));
      expect(Fmt.istNow().isUtc, isFalse);
    });
    test('api date', () => expect(Fmt.apiDate(DateTime(2026, 1, 5)), '2026-01-05'));
  });

  group('IntroPolicy (EverlastingLove once per day)', () {
    final now = DateTime(2026, 12, 11, 9);
    test('shows when never shown', () => expect(IntroPolicy.shouldShow(enabled: true, lastShown: null, now: now), isTrue));
    test('hidden later the same day', () => expect(IntroPolicy.shouldShow(enabled: true, lastShown: '2026-12-11', now: now), isFalse));
    test('shows again next day', () => expect(IntroPolicy.shouldShow(enabled: true, lastShown: '2026-12-10', now: now), isTrue));
    test('hidden when admin turned it off', () => expect(IntroPolicy.shouldShow(enabled: false, lastShown: null, now: now), isFalse));
  });

  group('JSON models', () {
    test('AppConfig reads the real /api/public/app-config shape', () {
      final c = AppConfig.fromJson({
        'appName': 'RideBooking',
        'developerCredit': 'Made by Nissy',
        'defaultLanguage': 'te',
        'languages': [
          {'code': 'en', 'name': 'English', 'nativeName': 'English'},
          {'code': 'te', 'name': 'Telugu', 'nativeName': 'తెలుగు'},
        ],
        'everlastingLoveIntro': {'enabled': false, 'frequency': 'ONCE_PER_DAY'},
        'paymentMethods': ['CASH', 'UPI'],
        'paymentSandbox': true,
        'emergencyNumber': '112',
      });
      expect(c.introEnabled, isFalse);
      expect(c.defaultLanguage, 'te');
      expect(c.languages, ['en', 'te']);
      expect(c.paymentMethods, ['CASH', 'UPI']);
      expect(c.sandboxPayments, isTrue);
      // The app shows the line exactly as Super Admin set it.
      expect(c.developerCredit, 'Made by Nissy');
    });
    test('AppConfig keeps safe defaults on empty json', () {
      final c = AppConfig.fromJson({});
      expect(c.introEnabled, isTrue);
      expect(c.emergencyNumber, '112');
      expect(c.developerCredit, isEmpty);
    });
    test('UserView roles', () {
      final u = UserView.fromJson({'id': 5, 'phone': '9000000030', 'fullName': 'Test Driver', 'roles': ['CUSTOMER', 'DRIVER']});
      expect(u.isDriver, isTrue);
      expect(u.isOperator, isFalse);
    });
    test('Payment and BusSeat parse numbers given as strings', () {
      final p = Payment.fromJson({'paymentRef': 'PAY1', 'amount': '450.00', 'status': 'CREATED', 'method': 'UPI'});
      expect(p.amount, 450);
      final s = BusSeat.fromJson({'seatNumber': 'L1', 'deck': 'LOWER', 'row': 0, 'col': 1, 'seatType': 'SLEEPER', 'status': 'LOCKED', 'lockedByMe': true, 'price': 799});
      expect(s.selectable, isTrue);
      expect(s.price, 799);
    });
    test('Spring page and list both give items', () {
      expect(ApiClient.items({'content': [{'id': 1}]}).length, 1);
      expect(ApiClient.items([{'id': 1}, {'id': 2}]).length, 2);
      expect(ApiClient.items('x'), isEmpty);
    });
  });

  group('SeatGeometry', () {
    BusSeat b(String n, String deck, int row, int col, String type, double price, {String status = 'AVAILABLE'}) => BusSeat(
        number: n, deck: deck, row: row, col: col, type: type, position: null, ladiesOnly: false, status: status, lockedByMe: false, price: price);
    test('berths take two rows, walkway found, prices grouped, lower deck first', () {
      final lower = [b('L1', 'LOWER', 0, 0, 'SLEEPER', 1149), b('L2', 'LOWER', 0, 2, 'SEATER', 690), b('L3', 'LOWER', 1, 2, 'SEATER', 690, status: 'BOOKED')];
      final upper = [b('U1', 'UPPER', 0, 0, 'SLEEPER', 949)];
      expect(SeatGeometry.rowSpan(lower[0], lower), 2);
      expect(SeatGeometry.rowSpan(lower[1], lower), 1);
      expect(SeatGeometry.rows(lower), 2);
      expect(SeatGeometry.cols(lower), 3);
      expect(SeatGeometry.walkways(lower), [1]);
      expect(SeatGeometry.priceGroups([...lower, ...upper]).map((e) => '${e.key}:${e.value}').toList(), ['690:1', '949:1', '1149:1']);
      expect(SeatGeometry.deckOrder([...upper, ...lower]), ['LOWER', 'UPPER']);
      // Older layouts with berths on every row stay one row each.
      final old = [b('1', 'LOWER', 0, 0, 'SLEEPER', 500), b('2', 'LOWER', 1, 0, 'SLEEPER', 500)];
      expect(SeatGeometry.rowSpan(old[0], old), 1);
    });
  });

  group('SeatRules', () {
    test('select, unselect, limit and unavailable', () {
      final rules = SeatRules(maxSeats: 2);
      final sel = <String>{};
      expect(rules.toggle(sel, seat('A1')), SeatPick.added);
      expect(rules.toggle(sel, seat('A2')), SeatPick.added);
      expect(rules.toggle(sel, seat('A3')), SeatPick.limitReached);
      expect(rules.toggle(sel, seat('A1')), SeatPick.removed);
      expect(rules.toggle(sel, seat('B1', status: 'BOOKED')), SeatPick.notAvailable);
      expect(rules.toggle(sel, seat('B2', status: 'LOCKED')), SeatPick.notAvailable);
      expect(rules.toggle(sel, seat('B3', status: 'LOCKED', mine: true)), SeatPick.added);
      expect(sel, {'A2', 'B3'});
    });
    test('total and ladies rule', () {
      final seats = [seat('A1', price: 500), seat('A2', price: 650.5)];
      expect(SeatRules.total(seats, {'A1', 'A2'}), 1150.5);
      expect(SeatRules.ladiesViolations({'A1': 'MALE', 'A2': 'FEMALE', 'A3': null}, {'A1': true, 'A2': true, 'A3': true}), ['A1', 'A3']);
    });

    test('next to another customer: lady next to lady, man next to man', () {
      expect(SeatRules.neighbourViolations({'L4': 'MALE', 'L6': 'FEMALE', 'L7': 'MALE', 'L9': 'FEMALE'}, {'L4': 'FEMALE', 'L6': 'FEMALE', 'L7': 'MALE', 'L9': null}), ['L4']);
      expect(SeatRules.neighbourViolations({'L5': 'FEMALE'}, {'L5': 'NONE'}), ['L5']);
      final s = BusSeat.fromJson({'seatNumber': 'L5', 'row': 1, 'col': 1, 'status': 'AVAILABLE', 'price': 500, 'genderOnly': 'NONE'});
      expect(s.selectable, isFalse);
      final m = BusSeat.fromJson({'seatNumber': 'L6', 'row': 1, 'col': 3, 'status': 'AVAILABLE', 'price': 500, 'genderOnly': 'MALE'});
      expect(m.selectable, isTrue);
      expect(m.forMen, isTrue);
      expect(m.forWomen, isFalse);
    });
  });

  group('AppStrings', () {
    test('fallback order and placeholders', () {
      final s = AppStrings(const Locale('te'), {'hello_name': 'నమస్కారం, {name}'}, {'hello_name': 'Hello, {name}', 'only_en': 'English only'});
      expect(s.t('hello_name', {'name': 'Ravi'}), 'నమస్కారం, Ravi');
      expect(s.t('only_en'), 'English only');
      expect(s.t('unknown_key'), 'unknown_key');
      AppStrings.mergeServer('te', {'only_en': 'సర్వర్'});
      expect(s.t('only_en'), 'సర్వర్');
      AppStrings.clearServer();
    });
  });

  group('ApiClient with a fake server', () {
    test('backend error becomes ApiException with code', () async {
      final api = ApiClient(
          baseUrl: () => 'http://t',
          tokens: MemoryTokenStore(),
          client: fakeServer((r) async => http.Response(jsonEncode({'code': 'LADIES_SEAT', 'message': 'For women'}), 400)));
      await expectLater(
          api.post('/api/bus/bookings', {}), throwsA(isA<ApiException>().having((e) => e.code, 'code', 'LADIES_SEAT')));
    });

    test('401 refreshes the token once and repeats the call', () async {
      final tokens = MemoryTokenStore()..a = 'old'..r = 'r1';
      var refreshCalls = 0;
      final api = ApiClient(
        baseUrl: () => 'http://t',
        tokens: tokens,
        client: fakeServer((r) async {
          if (r.url.path == '/api/auth/refresh') {
            refreshCalls++;
            expect(jsonDecode(r.body)['refreshToken'], 'r1');
            return http.Response(jsonEncode({'accessToken': 'new', 'refreshToken': 'r2'}), 200);
          }
          if (r.headers['Authorization'] == 'Bearer new') return http.Response('{"ok":true}', 200);
          return http.Response('{"code":"UNAUTHORIZED","message":"x"}', 401);
        }),
      );
      final res = await api.get('/api/me');
      expect(res, {'ok': true});
      expect(refreshCalls, 1);
      expect(tokens.r, 'r2');
    });

    test('failed refresh clears tokens and reports session expired', () async {
      final tokens = MemoryTokenStore()..a = 'old'..r = 'bad';
      var expired = false;
      final api = ApiClient(
          baseUrl: () => 'http://t',
          tokens: tokens,
          client: fakeServer((r) async => http.Response('{"code":"UNAUTHORIZED","message":"x"}', 401)))
        ..onSessionExpired = () => expired = true;
      await expectLater(api.get('/api/me'), throwsA(isA<ApiException>()));
      expect(expired, isTrue);
      expect(tokens.a, isNull);
    });

    test('headers: idempotency key, language and query', () async {
      late http.Request seen;
      final api = ApiClient(
          baseUrl: () => 'http://t',
          tokens: MemoryTokenStore(),
          language: 'hi',
          client: fakeServer((r) async {
            seen = r;
            return http.Response('[]', 200);
          }));
      await api.post('/api/bus/bookings/1/pay', {'method': 'UPI'}, {'Idempotency-Key': 'k1'});
      expect(seen.headers['Idempotency-Key'], 'k1');
      expect(seen.headers['Accept-Language'], 'hi');
      await api.get('/api/driver/earnings', query: {'period': 'WEEKLY', 'empty': null});
      expect(seen.url.query, 'period=WEEKLY');
    });

    test('network failure is reported as NETWORK', () async {
      final api = ApiClient(baseUrl: () => 'http://t', tokens: MemoryTokenStore(), client: fakeServer((r) async => throw Exception('down')));
      await expectLater(api.get('/x'), throwsA(isA<ApiException>().having((e) => e.isNetwork, 'isNetwork', isTrue)));
    });
  });

  group('Daily journey quote', () {
    final n = journeyQuotes['en']!.length;
    test('English, Telugu and Hindi lists are parallel and not empty', () {
      expect(n, greaterThanOrEqualTo(20));
      expect(journeyQuotes['te']!.length, n);
      expect(journeyQuotes['hi']!.length, n);
      for (final l in journeyQuotes.values) {
        expect(l.every((q) => q.trim().isNotEmpty), isTrue);
        expect(l.toSet().length, n, reason: 'no duplicate quotes');
      }
    });
    test('same quote all day, whatever the time', () {
      expect(quoteFor(DateTime(2026, 12, 12, 0, 1), 'en'), quoteFor(DateTime(2026, 12, 12, 23, 59), 'en'));
    });
    test('changing language shows the same quote translated', () {
      final d = DateTime(2026, 12, 12);
      final i = quoteIndexFor(d);
      expect(quoteFor(d, 'te'), journeyQuotes['te']![i]);
      expect(quoteFor(d, 'hi'), journeyQuotes['hi']![i]);
      expect(quoteFor(d, 'xx'), journeyQuotes['en']![i], reason: 'unknown language falls back to English');
    });
    test('no quote repeats until every quote has been shown', () {
      for (final faith in [true, false]) {
        final pool = faith ? n : n - faithQuoteIndexes.length;
        // Start on the first day of a round, check two whole rounds.
        var day = DateTime.utc(2020).add(Duration(days: pool * 40));
        for (var round = 0; round < 2; round++) {
          final seen = <int>{};
          for (var i = 0; i < pool; i++) {
            seen.add(quoteIndexFor(day, includeFaith: faith));
            day = day.add(const Duration(days: 1));
          }
          expect(seen.length, pool, reason: 'faith=$faith round=$round');
        }
      }
    });
    test('never the same quote two days running', () {
      var day = DateTime(2026, 1, 1);
      var prev = -1;
      for (var i = 0; i < 400; i++) {
        final q = quoteIndexFor(day);
        expect(q, isNot(prev), reason: 'day $day');
        prev = q;
        day = day.add(const Duration(days: 1));
      }
    });
    test('faith quotes can be turned off', () {
      var day = DateTime(2026, 1, 1);
      for (var i = 0; i < 200; i++) {
        expect(faithQuoteIndexes.contains(quoteIndexFor(day, includeFaith: false)), isFalse);
        day = day.add(const Duration(days: 1));
      }
    });
  });

  group('Translations', () {
    Map<String, dynamic> arb(String l) => jsonDecode(File('assets/l10n/app_$l.arb').readAsStringSync()) as Map<String, dynamic>;
    final en = arb('en');
    for (final l in ['te', 'hi']) {
      test('$l has every English label with the same placeholders', () {
        final other = arb(l);
        final missing = en.keys.where((k) => !k.startsWith('@') && !other.containsKey(k)).toList();
        expect(missing, isEmpty);
        List<String> ph(String v) => RegExp(r'\{\w+\}').allMatches(v).map((m) => m.group(0)!).toList()..sort();
        for (final k in en.keys.where((k) => !k.startsWith('@'))) {
          expect(ph('${other[k]}'), ph('${en[k]}'), reason: '$l:$k');
        }
      });
    }
  });
}
