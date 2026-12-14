import 'package:flutter_test/flutter_test.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/auth/login_screen.dart';

void main() {
  test('without the server the app never advertises online payment or the sandbox', () {
    final c = AppConfig.fallback();
    expect(c.paymentMethods, ['CASH']);
    expect(c.sandboxPayments, isFalse);
  });

  test('environment comes from the server (C8)', () {
    expect(AppConfig.fromJson({'environment': 'DEV'}).environment, 'DEV');
    expect(AppConfig.fromJson({'environment': 'production'}).environment, 'PRODUCTION');
  });

  test('OTP notice never claims an SMS when none was sent', () {
    expect(OtpDeliveryNotice.message({'sent': true, 'delivery': 'SMS'}), isNull);
    expect(OtpDeliveryNotice.message({'sent': false, 'delivery': 'TEST'})!.$1, 'otp_dev_test_mode');
    expect(OtpDeliveryNotice.message({'sent': false, 'delivery': 'LOG'})!.$1, 'otp_dev_log_mode');
    final m = OtpDeliveryNotice.message({'sent': false, 'delivery': 'TEST', 'testOtp': '123456'})!;
    expect(m.$1, 'test_otp_hint');
    expect(m.$2, {'code': '123456'});
  });
}
