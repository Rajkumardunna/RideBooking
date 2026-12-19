import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/features/payment/payment_screens.dart';
import 'package:ridebokking/features/payment/razorpay_checkout.dart';

import 'helpers.dart';

class _FakeLauncher implements CheckoutLauncher {
  _FakeLauncher(this.result);
  final CheckoutResult result;
  Map<String, Object?>? opened;
  @override
  Future<CheckoutResult> open({required String keyId, required String orderId, required int amountPaise,
      required String description, String? name, String? phone, String? email}) async {
    opened = {'keyId': keyId, 'orderId': orderId, 'amountPaise': amountPaise};
    return result;
  }
}

void main() {
  tearDown(() => checkoutLauncher = RazorpayCheckoutLauncher());

  Future<String?> run(WidgetTester tester, _FakeLauncher fake, List<http.Request> calls) async {
    checkoutLauncher = fake;
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      calls.add(r);
      if (r.url.path == '/api/payments/methods') {
        return http.Response(jsonEncode({'methods': ['UPI'], 'provider': 'RAZORPAY', 'keyId': 'rzp_test_k', 'testMode': true}), 200);
      }
      if (r.url.path == '/api/payments/PAY9/verify') {
        return http.Response(jsonEncode({'paymentRef': 'PAY9', 'amount': 120.5, 'status': 'SUCCESS', 'method': 'UPI'}), 200);
      }
      return null;
    }));
    String? result;
    await tester.pumpWidget(wrap(s, Builder(builder: (context) => Scaffold(body: TextButton(
      onPressed: () async => result = await completeOnlinePayment(context,
          {'paymentRef': 'PAY9', 'amount': 120.5, 'status': 'CREATED', 'method': 'UPI', 'provider': 'RAZORPAY', 'providerOrderId': 'order_9'},
          'Bus ticket'),
      child: const Text('pay'),
    )))));
    await tester.pumpAndSettle();
    await tester.tap(find.text('pay'));
    await tester.pumpAndSettle();
    return result;
  }

  testWidgets('Razorpay checkout: the server checks the proof and decides the status', (tester) async {
    final calls = <http.Request>[];
    final fake = _FakeLauncher(CheckoutResult.success(CheckoutProof('pay_9', 'sig_9')));
    expect(await run(tester, fake, calls), 'SUCCESS');
    expect(fake.opened, {'keyId': 'rzp_test_k', 'orderId': 'order_9', 'amountPaise': 12050});
    final verify = calls.firstWhere((r) => r.url.path.endsWith('/verify'));
    expect(jsonDecode(verify.body), {'providerPaymentId': 'pay_9', 'signature': 'sig_9'});
  });

  testWidgets('Razorpay checkout closed by the user: nothing is sent, booking stays unpaid', (tester) async {
    final calls = <http.Request>[];
    expect(await run(tester, _FakeLauncher(CheckoutResult.cancelled()), calls), isNull);
    expect(calls.where((r) => r.url.path.endsWith('/verify')), isEmpty);
  });

  testWidgets('Payment history loads the list (the server answers a page of payments)', (tester) async {
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path == '/api/payments') {
        return http.Response(jsonEncode({'content': [
          {'paymentRef': 'PAY77', 'amount': 450, 'status': 'SUCCESS', 'method': 'UPI', 'purpose': 'BUS_BOOKING'},
        ]}), 200);
      }
      return null;
    }));
    await tester.pumpWidget(wrap(s, const PaymentHistoryScreen()));
    await tester.pumpAndSettle();
    expect(find.textContaining('PAY77'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
