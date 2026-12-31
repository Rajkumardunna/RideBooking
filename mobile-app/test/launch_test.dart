import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/app.dart';
import 'package:ridebokking/core/branding.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/driver/driver_onboarding.dart';
import 'package:ridebokking/features/home/home_shell.dart';
import 'package:ridebokking/features/home/launch_home.dart';

import 'helpers.dart';

Map<String, Object?> _config({bool booking = false, bool open = true}) => {
      'customerBooking': booking,
      'everlastingLoveIntro': {'enabled': false},
      'portals': {'operator': 'https://op.example/'},
      'launch': {
        'title': {'en': 'Drive or run your bus', 'te': 'TE title'},
        'text': {'en': 'Drivers and bus operators first.'},
        'driver': {
          'open': open,
          'text': {'en': 'Bring your licence.'},
          'price': {'en': 'Monthly price: Bike ₹199'},
          'counts': {'en': '12 registered · 5 in process · 2 rejected'},
          if (open) 'offer': {'en': 'First 999 drivers: 9 months free'},
          if (open) 'spotsLeft': {'en': '990 spots left'},
        },
        'bus': {'open': false, 'text': {'en': 'Register your travels.'}},
      },
    };

UserView _user(List<String> roles) => UserView.fromJson({'id': 1, 'phone': '9000000001', 'fullName': 'Ravi Kumar', 'roles': roles});

void main() {
  testWidgets('customer booking off, signed out: only the two sign-ups, with the offer and spots left', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    s.config = AppConfig.fromJson(_config());
    await tester.pumpWidget(wrap(s, const RootGate()));
    await tester.pump(const Duration(seconds: 1));
    expect(find.byType(LaunchHome), findsOneWidget);
    expect(find.text('Drive or run your bus'), findsOneWidget);
    expect(find.text('First 999 drivers: 9 months free'), findsOneWidget);
    expect(find.text('990 spots left'), findsOneWidget);
    expect(find.text('Monthly price: Bike ₹199'), findsOneWidget);
    expect(find.text('12 registered · 5 in process · 2 rejected'), findsOneWidget);
    expect(find.byKey(const Key('launch_driver')), findsOneWidget);
    expect(find.text('BookTheBus'), findsNothing);
    expect(find.byKey(const Key('guest_continue')), findsNothing);

    // Sign in stays, without customer sign-up or guest browsing
    await tester.tap(find.byKey(const Key('launch_signin')));
    await tester.pump();
    await tester.pump(const Duration(seconds: 1));
    expect(find.byKey(const Key('login_phone')), findsOneWidget);
    expect(find.text('Create account'), findsNothing);
    expect(find.text('LocalRide'), findsNothing);
  });

  testWidgets('customer booking off, signed in: no My Trips tab; Driver sign-up opens driver mode', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    s.config = AppConfig.fromJson(_config(open: false));
    s.user = _user(['CUSTOMER']);
    await tester.pumpWidget(wrap(s, const HomeShell()));
    await tester.pump(const Duration(seconds: 1));
    expect(find.byType(CustomerHome), findsNothing);
    expect(find.byType(NavigationDestination), findsNWidgets(3));
    expect(find.text('First 999 drivers: 9 months free'), findsNothing); // offer full or off: sign-up only
    expect(find.text('Bring your licence.'), findsOneWidget);
    await tester.tap(find.byKey(const Key('launch_driver')));
    await tester.pump(const Duration(seconds: 1));
    expect(s.driverMode, isTrue);
  });

  testWidgets('customer booking on: the normal home', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    s.config = AppConfig.fromJson(_config(booking: true));
    s.user = _user(['CUSTOMER']);
    await tester.pumpWidget(wrap(s, const HomeShell()));
    await tester.pump(const Duration(seconds: 1));
    expect(find.byType(CustomerHome), findsOneWidget);
    expect(find.byType(LaunchHome), findsNothing);
  });

  testWidgets('first ride free note: only when the server sends it', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    await tester.pumpWidget(wrap(s, const Column(children: [FirstRideNote(text: {'en': 'Your first ride is free'}), FirstRideNote(text: null)])));
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('Your first ride is free'), findsOneWidget);
    expect(find.byType(Text), findsOneWidget);
  });

  testWidgets('driver registration without a vehicle asks for it, also after it was submitted', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    Map<String, dynamic> view(List<Object> vehicles) => {
          'profile': {'userId': 1, 'status': 'PENDING'},
          'vehicles': vehicles,
          'documents': <Object>[],
          'requirements': [{'ownerType': 'DRIVER', 'ownerId': 1, 'docType': 'IDENTITY', 'state': 'PENDING_REVIEW'}],
        };
    await tester.pumpWidget(wrap(s, Scaffold(body: DriverOnboardingView(view: view([]), reload: () async {}))));
    await tester.pump(const Duration(seconds: 1));
    expect(find.byKey(const Key('todo_vehicle')), findsOneWidget);
    await tester.pumpWidget(wrap(s, Scaffold(body: DriverOnboardingView(
        view: view([{'id': 2, 'vehicleType': 'BIKE', 'registrationNumber': 'AP39TA1234', 'status': 'PENDING'}]), reload: () async {}))));
    await tester.pump(const Duration(seconds: 1));
    expect(find.byKey(const Key('todo_vehicle')), findsNothing);
  });

  test('config: older server means on; off is remembered for the next start; Telugu falls back to English', () {
    expect(AppConfig.fromJson({}).customerBooking, isTrue);
    final cached = AppConfig.fromJson(decodeBrandingCache(brandingCacheOf(_config()))!);
    expect(cached.customerBooking, isFalse);
    expect(cached.launch.driver.open, isTrue);
    expect(cached.operatorPortalUrl, 'https://op.example/');
    expect(AppConfig.fromJson(decodeBrandingCache(brandingCacheOf(_config(booking: true)))!).customerBooking, isTrue);
    expect(LaunchHome.operatorSignUp('https://op.example/').toString(), 'https://op.example/?signup=1');
    expect(jsonEncode(cached.launch.title), contains('TE title'));
  });
}
