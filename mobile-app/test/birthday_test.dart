import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/bus/bus_booking_screens.dart' show birthdayRow;
import 'package:ridebokking/features/home/birthday_card.dart';
import 'package:ridebokking/ui/date_of_birth_field.dart';

import 'helpers.dart';

http.Response _json(Object o) => http.Response(jsonEncode(o), 200, headers: {'content-type': 'application/json; charset=utf-8'});

void main() {
  test('date of birth rules come from app-config, with safe defaults for an older server', () {
    final c = AppConfig.fromJson({'dateOfBirth': {'signup': 'REQUIRED', 'locked': false, 'note': '50% off'}});
    expect(c.dateOfBirth.signup, 'REQUIRED');
    expect(c.dateOfBirth.locked, isFalse);
    expect(c.dateOfBirth.note, '50% off');
    expect(AppConfig.fromJson({}).dateOfBirth.signup, 'OPTIONAL');
    expect(AppConfig.fromJson({}).dateOfBirth.locked, isTrue);
  });

  testWidgets('home card shows the words from the server, or nothing', (tester) async {
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async => r.url.path == '/api/bus/birthday-offer'
        ? _json({'state': 'ACTIVE', 'title': 'Happy birthday, Ravi!', 'text': 'Your gift: 50% off one bus ticket.'})
        : null));
    await tester.pumpWidget(wrap(s, const Scaffold(body: BirthdayCard())));
    await tester.pumpAndSettle();
    expect(find.text('Happy birthday, Ravi!'), findsOneWidget);
    expect(find.byKey(const Key('birthday_add_dob')), findsNothing);
    await tester.pumpWidget(const SizedBox());

    final none = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async => _json({'state': 'NONE'})));
    await tester.pumpWidget(wrap(none, const Scaffold(body: BirthdayCard())));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('birthday_card')), findsNothing);
  });

  testWidgets('field: required needs a date, locked cannot be opened', (tester) async {
    final s = await makeState(prefs: {'language': 'en'});
    final form = GlobalKey<FormState>();
    await tester.pumpWidget(wrap(s, Scaffold(body: Form(key: form, child: DateOfBirthField(value: null, required: true, onChanged: (_) {})))));
    await tester.pumpAndSettle();
    expect(form.currentState!.validate(), isFalse);
    await tester.pump();
    expect(find.text('Choose your date of birth'), findsOneWidget);
    await tester.tap(find.text('Tap to choose'));
    await tester.pumpAndSettle();
    expect(find.byType(DatePickerDialog), findsOneWidget);

    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(wrap(s, Scaffold(body: DateOfBirthField(value: DateTime(1995, 6, 15), locked: true, onChanged: (_) {}))));
    await tester.pumpAndSettle();
    await tester.tap(find.text('15 Jun 1995'));
    await tester.pumpAndSettle();
    expect(find.byType(DatePickerDialog), findsNothing);
  });

  testWidgets('fare line: Super Admin name in English, own translation in Telugu', (tester) async {
    final q = {'birthdayDiscount': 250, 'birthdayLabel': 'Birthday gift'};
    for (final (lang, label) in [('en', 'Birthday gift'), ('te', 'పుట్టినరోజు తగ్గింపు')]) {
      final s = await makeState(prefs: {'language': lang});
      await tester.pumpWidget(wrap(s, Scaffold(body: Builder(builder: (c) => Column(children: birthdayRow(c, q))))));
      await tester.pumpAndSettle();
      expect(find.text(label), findsOneWidget);
      expect(find.text('− ₹250'), findsOneWidget);
      await tester.pumpWidget(const SizedBox());
    }
  });
}
