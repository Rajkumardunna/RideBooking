import 'dart:async';

import 'package:razorpay_flutter/razorpay_flutter.dart';

/// Proof that Razorpay returns after a successful checkout. The server checks it (signature + captured).
class CheckoutProof {
  CheckoutProof(this.paymentId, this.signature);
  final String paymentId;
  final String signature;
}

/// Result of opening the checkout: proof, cancelled (null proof, no error) or an error message.
class CheckoutResult {
  CheckoutResult.success(CheckoutProof this.proof) : error = null;
  CheckoutResult.cancelled() : proof = null, error = null;
  CheckoutResult.failed(String this.error) : proof = null;
  final CheckoutProof? proof;
  final String? error;
}

/// Opens a payment checkout. Replaced by a fake in widget tests.
abstract class CheckoutLauncher {
  Future<CheckoutResult> open({
    required String keyId,
    required String orderId,
    required int amountPaise,
    required String description,
    String? name,
    String? phone,
    String? email,
  });
}

/// Razorpay's native checkout (cards, UPI and net banking are entered in Razorpay's own screens, never in this app).
class RazorpayCheckoutLauncher implements CheckoutLauncher {
  @override
  Future<CheckoutResult> open({
    required String keyId,
    required String orderId,
    required int amountPaise,
    required String description,
    String? name,
    String? phone,
    String? email,
  }) {
    final done = Completer<CheckoutResult>();
    final rz = Razorpay();
    void finish(CheckoutResult r) {
      if (!done.isCompleted) done.complete(r);
      rz.clear();
    }

    rz.on(Razorpay.EVENT_PAYMENT_SUCCESS, (PaymentSuccessResponse r) {
      final id = r.paymentId, sig = r.signature;
      finish(id != null && sig != null ? CheckoutResult.success(CheckoutProof(id, sig)) : CheckoutResult.failed('Payment could not be confirmed'));
    });
    rz.on(Razorpay.EVENT_PAYMENT_ERROR, (PaymentFailureResponse r) {
      // Code 2 = cancelled by the user.
      finish(r.code == Razorpay.PAYMENT_CANCELLED ? CheckoutResult.cancelled() : CheckoutResult.failed(r.message ?? 'Payment failed'));
    });
    rz.on(Razorpay.EVENT_EXTERNAL_WALLET, (ExternalWalletResponse r) => finish(CheckoutResult.failed('This wallet is not supported')));
    rz.open({
      'key': keyId,
      'order_id': orderId,
      'amount': amountPaise,
      'currency': 'INR',
      'name': 'RideBooking',
      'description': description,
      'prefill': {
        'name': ?name,
        'contact': ?phone,
        'email': ?email,
      },
      'theme': {'color': '#0F766E'},
    });
    return done.future;
  }
}

/// The launcher used by the app; tests set a fake here.
CheckoutLauncher checkoutLauncher = RazorpayCheckoutLauncher();
