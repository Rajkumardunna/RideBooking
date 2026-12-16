import 'dart:convert';

import 'package:flutter/services.dart' show SystemChannels;
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/journey_quotes.dart';
import 'package:ridebokking/app.dart';
import 'package:ridebokking/core/intro_policy.dart';
import 'package:ridebokking/core/l10n.dart';
import 'package:ridebokking/features/auth/login_screen.dart';
import 'package:ridebokking/features/bus/bus_booking_screens.dart';
import 'package:ridebokking/features/home/home_shell.dart' show OffersCarousel;
import 'package:ridebokking/features/intro/intro_screen.dart';
import 'package:ridebokking/features/profile/profile_screen.dart' show staffPortalPath;
import 'package:ridebokking/ui/auth_gate.dart';

import 'helpers.dart';

class _Probe extends StatelessWidget {
  const _Probe();
  @override
  Widget build(BuildContext context) => Scaffold(
        body: Column(children: [
          Text(context.tr('nav_home'), key: const Key('probe_text')),
          Text(Theme.of(context).brightness.name, key: const Key('probe_brightness')),
        ]),
      );
}

void main() {
  testWidgets('login: empty and wrong phone show validation messages', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    await tester.pumpWidget(wrap(s, const LoginScreen()));
    await tester.pumpAndSettle();

    await tester.ensureVisible(find.byKey(const Key('login_submit')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('login_submit')));
    await tester.pump();
    expect(find.text('Enter a valid 10-digit mobile number'), findsOneWidget);

    await tester.enterText(find.byKey(const Key('login_phone')), '5000000020');
    await tester.enterText(find.byKey(const Key('login_password')), 'short');
    await tester.tap(find.byKey(const Key('login_submit')));
    await tester.pump();
    expect(find.text('Enter a valid 10-digit mobile number'), findsOneWidget);
    expect(find.text('Use 8 to 72 characters'), findsOneWidget);

    await tester.enterText(find.byKey(const Key('login_phone')), '9000000020');
    await tester.tap(find.byKey(const Key('login_submit')));
    await tester.pump();
    expect(find.text('Enter a valid 10-digit mobile number'), findsNothing);
  });

  testWidgets('language switch changes text (English → Telugu → Hindi)', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    await tester.pumpWidget(wrap(s, const _Probe()));
    await tester.pumpAndSettle();
    expect(find.text('Home'), findsOneWidget);

    await s.setLanguage('te');
    await tester.pumpAndSettle();
    expect(find.text('హోమ్'), findsOneWidget);

    await s.setLanguage('hi');
    await tester.pumpAndSettle();
    expect(find.text('होम'), findsOneWidget);
    expect(s.prefs.language, 'hi');
  });

  testWidgets('OTP boxes: tapping after the keyboard was closed reopens it and typed digits fill the boxes', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    final code = TextEditingController();
    final focus = FocusNode();
    String? completed;
    await tester.pumpWidget(wrap(s, Scaffold(body: OtpBoxes(controller: code, focusNode: focus, onCompleted: (v) => completed = v))));
    await tester.pumpAndSettle();
    expect(focus.hasFocus, isTrue);

    // Keyboard closed (Back button), then the person taps the boxes again.
    await SystemChannels.textInput.invokeMethod<void>('TextInput.hide');
    await tester.pump();
    expect(tester.testTextInput.isVisible, isFalse);
    await tester.tap(find.byKey(const Key('otp_field')));
    await tester.pumpAndSettle();
    expect(focus.hasFocus, isTrue);
    expect(tester.testTextInput.isVisible, isTrue);

    await tester.enterText(find.byKey(const Key('otp_field')), '172006');
    await tester.pump();
    expect(find.text('7'), findsOneWidget);
    expect(find.text('6'), findsOneWidget);
    expect(completed, '172006');

    // Re-attaching from code (used when the screen opens) keeps the field focused with the keyboard up.
    showOtpKeyboard(focus);
    await tester.pumpAndSettle();
    expect(focus.hasFocus, isTrue);
    expect(tester.testTextInput.isVisible, isTrue);
  });

  testWidgets('new passwords need 8+ characters with a letter and a number (same rule as the server)', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    late BuildContext ctx;
    await tester.pumpWidget(wrap(s, Builder(builder: (c) {
      ctx = c;
      return const SizedBox();
    })));
    await tester.pumpAndSettle();
    expect(newPasswordValidator(ctx, 'short1'), 'Use 8 to 72 characters');
    expect(newPasswordValidator(ctx, 'onlyletters'), 'Use at least one letter and one number');
    expect(newPasswordValidator(ctx, '12345678'), 'Use at least one letter and one number');
    expect(newPasswordValidator(ctx, 'Travel2026'), isNull);
    // Signing in still accepts any existing password of 8+ characters.
    expect(passwordValidator(ctx, 'onlyletters'), isNull);
  });

  test('staff accounts are pointed to their own web portal; customers and drivers are not', () {
    expect(staffPortalPath({'CUSTOMER', 'SUPER_ADMIN'}), ':5173');
    expect(staffPortalPath({'CUSTOMER', 'CITY_ADMIN'}), ':5173');
    expect(staffPortalPath({'CUSTOMER', 'SUPPORT_ADMIN'}), ':5173');
    expect(staffPortalPath({'CUSTOMER', 'OPERATOR'}), ':5174');
    expect(staffPortalPath({'CUSTOMER', 'DRIVER'}), isNull);
    expect(staffPortalPath({'CUSTOMER'}), isNull);
  });

  testWidgets('theme switch: light → dark', (tester) async {
    final s = await makeState(prefs: {'language': 'en', 'themeMode': 'LIGHT'});
    await tester.pumpWidget(wrap(s, const _Probe()));
    await tester.pumpAndSettle();
    expect(find.text('light'), findsOneWidget);
    await s.setTheme('DARK');
    await tester.pumpAndSettle();
    expect(find.text('dark'), findsOneWidget);
    expect(s.prefs.themeMode, 'DARK');
  });

  testWidgets('seat map: free seat selectable, booked seat refused', (tester) async {
    final seats = [
      {'seatNumber': 'A1', 'deck': 'LOWER', 'row': 0, 'col': 0, 'seatType': 'SEATER', 'position': 'WINDOW', 'ladiesOnly': false, 'status': 'AVAILABLE', 'lockedByMe': false, 'price': 600},
      {'seatNumber': 'A2', 'deck': 'LOWER', 'row': 0, 'col': 1, 'seatType': 'SEATER', 'position': 'AISLE', 'ladiesOnly': false, 'status': 'BOOKED', 'lockedByMe': false, 'price': 600, 'bookedGender': 'FEMALE'},
      {'seatNumber': 'B1', 'deck': 'LOWER', 'row': 1, 'col': 0, 'seatType': 'SEATER', 'position': 'WINDOW', 'ladiesOnly': true, 'status': 'AVAILABLE', 'lockedByMe': false, 'price': 650},
    ];
    final s = await makeState(
        prefs: {'language': 'en'},
        client: fakeServer((r) async => r.url.path.endsWith('/bus/trips/7/seats') ? http.Response(jsonEncode(seats), 200) : null));
    await tester.pumpWidget(wrap(s, const SeatMapScreen(tripId: 7, card: {})));
    await tester.pumpAndSettle();

    FilledButton cont() => tester.widget<FilledButton>(find.byKey(const Key('seat_continue')));
    expect(cont().onPressed, isNull);

    await tester.tap(find.byKey(const Key('seat_A1')));
    await tester.pump();
    expect(cont().onPressed, isNotNull);
    String total() => tester.widget<Text>(find.byKey(const Key('seat_total'))).data!;
    expect(total(), '₹600');

    await tester.tap(find.byKey(const Key('seat_A2')));
    await tester.pump();
    expect(find.text('This seat is not available'), findsOneWidget);

    await tester.tap(find.byKey(const Key('seat_B1')));
    await tester.pump();
    expect(total(), '₹1,250');

    await tester.tap(find.byKey(const Key('seat_A1')));
    await tester.tap(find.byKey(const Key('seat_B1')));
    await tester.pump();
    expect(cont().onPressed, isNull);
  });

  testWidgets('seat map: Lower and Upper decks, berths, sold out, walkway and price buttons', (tester) async {
    Map<String, Object?> seat(String n, String deck, int row, int col, String type, int price, {String status = 'AVAILABLE', bool ladies = false, String? g}) =>
        {'seatNumber': n, 'deck': deck, 'row': row, 'col': col, 'seatType': type, 'position': 'WINDOW', 'ladiesOnly': ladies,
         'status': status, 'lockedByMe': false, 'price': price, 'bookedGender': g};
    final seats = [
      seat('L1', 'LOWER', 0, 0, 'SLEEPER', 1149),
      seat('L2', 'LOWER', 0, 2, 'SEATER', 690),
      seat('L3', 'LOWER', 0, 3, 'SEATER', 690, ladies: true),
      seat('L4', 'LOWER', 1, 2, 'SEATER', 690, status: 'BOOKED', g: 'FEMALE'),
      seat('L5', 'LOWER', 1, 3, 'SEATER', 690),
      seat('U1', 'UPPER', 0, 0, 'SLEEPER', 1049),
      seat('U2', 'UPPER', 0, 2, 'SLEEPER', 949, status: 'BOOKED'),
      seat('U3', 'UPPER', 0, 3, 'SLEEPER', 949),
    ];
    final s = await makeState(
        prefs: {'language': 'en'},
        client: fakeServer((r) async => r.url.path.endsWith('/bus/trips/8/seats') ? http.Response(jsonEncode(seats), 200) : null));
    await tester.pumpWidget(wrap(s, const SeatMapScreen(tripId: 8, card: {})));
    await tester.pumpAndSettle();

    expect(find.text('Lower deck'), findsOneWidget);
    expect(find.text('Upper deck'), findsOneWidget);
    expect(find.text('Sold out'), findsNWidgets(2));
    expect(find.text('WALKWAY'), findsNWidgets(2));
    // A berth is twice as long as a seat.
    final berth = tester.getSize(find.byKey(const Key('seat_L1')));
    final chair = tester.getSize(find.byKey(const Key('seat_L2')));
    expect(berth.height, greaterThan(chair.height * 1.8));
    // Price buttons: All + 4 prices; 690 has 3 free seats.
    expect(find.byKey(const Key('price_all')), findsOneWidget);
    expect(find.text('3 seats'), findsOneWidget);
    await tester.tap(find.byKey(const Key('price_1149')));
    await tester.pump();
    double opacityOf(String n) => tester.widget<Opacity>(find.ancestor(of: find.byKey(Key('seat_$n')), matching: find.byType(Opacity)).first).opacity;
    expect(opacityOf('L2'), lessThan(1));
    expect(opacityOf('L1'), 1);
    await tester.tap(find.byKey(const Key('price_all')));
    await tester.pump();
    expect(opacityOf('L2'), 1);
  });

  testWidgets('offers on the home screen slide by themselves', (tester) async {
    final offers = [
      for (final c in ['FIRST10', 'NIGHT50', 'WEEKEND'])
        {'code': c, 'title': 'Offer $c', 'description': 'Save on $c', 'discountType': 'PERCENT', 'discountValue': 10},
    ];
    final s = await makeState(
        prefs: {'language': 'en'},
        client: fakeServer((r) async => r.url.path.endsWith('/public/bus/offers') ? http.Response(jsonEncode(offers), 200) : null));
    await tester.pumpWidget(wrap(s, const Scaffold(body: SingleChildScrollView(child: OffersCarousel()))));
    await tester.pumpAndSettle();
    final carousel = find.byKey(const Key('offers_carousel'));
    expect(carousel, findsOneWidget);
    int page() => tester.widget<PageView>(carousel).controller!.page!.round();
    expect(page(), 0);
    await tester.pump(const Duration(seconds: 4));
    await tester.pumpAndSettle();
    expect(page(), 1);
    await tester.pump(const Duration(seconds: 4));
    await tester.pumpAndSettle();
    expect(page(), 2);
    await tester.pump(const Duration(seconds: 4));
    await tester.pumpAndSettle();
    expect(page(), 0); // back to the first offer
    await tester.pumpWidget(const SizedBox()); // stops the timer
  });

  testWidgets('daily welcome with the journey quote shows once per day', (tester) async {
    final s = await makeState(prefs: {'language': 'en', 'introLastShown': '2000-01-01'});
    await tester.pumpWidget(wrap(s, const RootGate()));
    // The welcome moves on by itself after the splash time (2.6 s + 1.4 s); look at it before that.
    await tester.pump(const Duration(milliseconds: 100));
    await tester.pump(const Duration(milliseconds: 2600));
    expect(find.byType(IntroScreen), findsOneWidget);
    expect(find.text('RideBooking'), findsWidgets);
    final quote = tester.widget<Text>(find.byKey(const Key('daily_quote'))).data;
    expect(quote, quoteFor(DateTime.now(), 'en'));

    await tester.tap(find.byKey(const Key('welcome_continue')));
    await tester.pumpAndSettle();
    expect(find.byType(IntroScreen), findsNothing);
    expect(find.byType(LoginScreen), findsOneWidget);
    expect(s.prefs.introLastShown, IntroPolicy.dayKey(DateTime.now()));

    // Same day, app opened again: no intro.
    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(wrap(s, const RootGate()));
    await tester.pumpAndSettle();
    expect(find.byType(IntroScreen), findsNothing);
    expect(find.byType(LoginScreen), findsOneWidget);
  });

  testWidgets('guest: explore without an account; protected action asks to sign in', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    await tester.pumpWidget(wrap(s, const LoginScreen()));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.byKey(const Key('guest_continue')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('guest_continue')));
    await tester.pumpAndSettle();
    expect(s.guest, isTrue);
    expect(s.loggedIn, isFalse);

    await tester.pumpWidget(wrap(
        s,
        Builder(
            builder: (c) => Scaffold(
                body: Center(child: TextButton(onPressed: () => requireLogin(c), child: const Text('Book now')))))));
    await tester.tap(find.text('Book now'));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('sheet_signin')), findsOneWidget);
  });

  testWidgets('role decides the start screen: driver vs customer', (tester) async {
    final s = await makeState(prefs: {'language': 'en', 'guestMode': true});
    Map<String, dynamic> login(List<String> roles) => {
          'accessToken': 'a',
          'refreshToken': 'r',
          'user': {'id': 1, 'phone': '9000000001', 'fullName': 'Test User', 'roles': roles},
        };
    await s.onLoggedIn(login(['CUSTOMER', 'DRIVER']));
    expect(s.driverMode, isTrue);
    expect(s.guest, isFalse);
    await s.onLoggedIn(login(['CUSTOMER']));
    expect(s.driverMode, isFalse);
  });
}
