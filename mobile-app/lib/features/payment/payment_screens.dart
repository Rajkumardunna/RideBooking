import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import 'razorpay_checkout.dart';

/// Lets the user pick a payment method allowed by Admin (from app-config).
class PaymentMethodPicker extends StatelessWidget {
  const PaymentMethodPicker({super.key, required this.value, required this.onChanged, this.allowCash = false});
  final String? value;
  final ValueChanged<String> onChanged;
  final bool allowCash;

  static IconData icon(String m) => switch (m) {
        'UPI' => Icons.qr_code_2_rounded,
        'DEBIT_CARD' || 'CREDIT_CARD' => Icons.credit_card_rounded,
        'NET_BANKING' => Icons.account_balance_rounded,
        'CASH' => Icons.payments_outlined,
        _ => Icons.account_balance_wallet_outlined,
      };

  @override
  Widget build(BuildContext context) {
    final methods = context
        .watch<AppState>()
        .config
        .paymentMethods
        .where((m) => m != 'WALLET' && (allowCash || m != 'CASH'))
        .toList();
    return RadioGroup<String>(
      groupValue: value,
      onChanged: (v) {
        if (v != null) onChanged(v);
      },
      child: Column(children: [
        for (final m in methods)
          RadioListTile<String>(
            value: m,
            secondary: Icon(icon(m)),
            title: Text(context.tr('pay_$m')),
            contentPadding: EdgeInsets.zero,
          ),
      ]),
    );
  }
}

/// TESTING ONLY. Plays the part of the payment gateway: the tester chooses success or failure.
/// No real money moves. Returns the final payment status, or null if closed.
class SandboxPaymentScreen extends StatefulWidget {
  const SandboxPaymentScreen({super.key, required this.paymentRef, required this.amount, required this.description});
  final String paymentRef;
  final double amount;
  final String description;

  @override
  State<SandboxPaymentScreen> createState() => _SandboxPaymentScreenState();
}

class _SandboxPaymentScreenState extends State<SandboxPaymentScreen> {
  bool _busy = false;

  Future<void> _complete(bool success) async {
    setState(() => _busy = true);
    try {
      final r = await context.read<AppState>().api.post('/api/payments/${widget.paymentRef}/sandbox/complete',
          {'success': success, if (!success) 'failureReason': 'Tester chose failure'});
      if (mounted) Navigator.pop(context, Payment.fromJson(r as Map<String, dynamic>).status);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('test_payment_title'))),
      body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        Container(
          padding: const EdgeInsets.all(RbSpace.md),
          decoration: BoxDecoration(color: RbColors.warning.withValues(alpha: 0.14), borderRadius: BorderRadius.circular(16)),
          child: Row(children: [
            const Icon(Icons.science_rounded, color: RbColors.warning),
            const SizedBox(width: 12),
            Expanded(child: Text(context.tr('test_payment_notice'))),
          ]),
        ),
        const SizedBox(height: RbSpace.lg),
        Text(widget.description, style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        Text(Fmt.money(widget.amount), style: Theme.of(context).textTheme.headlineMedium),
        Text('${context.tr('payment_ref')}: ${widget.paymentRef}', style: Theme.of(context).textTheme.bodySmall),
        const SizedBox(height: RbSpace.xl),
        FilledButton.icon(
          key: const Key('sandbox_success'),
          onPressed: _busy ? null : () => _complete(true),
          icon: const Icon(Icons.check_circle_outline),
          label: Text(context.tr('test_payment_success')),
        ),
        const SizedBox(height: RbSpace.md),
        OutlinedButton.icon(
          onPressed: _busy ? null : () => _complete(false),
          icon: const Icon(Icons.cancel_outlined),
          label: Text(context.tr('test_payment_failure')),
        ),
      ]),
    );
  }
}

/// After a module API created a payment: CASH needs nothing more. Online payments open the sandbox screen
/// (local testing server) or Razorpay's checkout (hosted DEV uses Razorpay TEST mode: no real money moves).
/// The server always checks Razorpay's proof; the app never decides that a payment succeeded.
Future<String?> completeOnlinePayment(BuildContext context, Map<String, dynamic> paymentJson, String description) async {
  final p = Payment.fromJson(paymentJson);
  if (p.method == 'CASH' || p.status == 'SUCCESS') return p.status;
  final s = context.read<AppState>();
  if (p.provider == 'SANDBOX_SIMULATOR' || (p.provider == null && s.config.sandboxPayments)) {
    return Navigator.push<String>(
      context,
      MaterialPageRoute(builder: (_) => SandboxPaymentScreen(paymentRef: p.ref, amount: p.amount, description: description)),
    );
  }
  if (p.provider == 'RAZORPAY' && p.providerOrderId != null) {
    try {
      final m = await s.api.get('/api/payments/methods') as Map<String, dynamic>;
      final keyId = m['keyId'] as String?;
      if (keyId == null) throw Exception(context.mounted ? context.tr('gateway_not_configured') : 'Online payment is not available');
      if (m['testMode'] == true && context.mounted) showInfo(context, context.tr('razorpay_test_notice'));
      final u = s.user;
      final r = await checkoutLauncher.open(
        keyId: keyId,
        orderId: p.providerOrderId!,
        amountPaise: (p.amount * 100).round(),
        description: description,
        name: u?.fullName,
        phone: u?.phone,
        email: u?.email,
      );
      if (r.proof == null) {
        if (r.error != null && context.mounted) showInfo(context, r.error!);
        return null; // the booking stays unpaid until it times out; the user can try again
      }
      final done = await s.api.post('/api/payments/${p.ref}/verify',
          {'providerPaymentId': r.proof!.paymentId, 'signature': r.proof!.signature});
      return Payment.fromJson(done as Map<String, dynamic>).status;
    } catch (e) {
      if (context.mounted) showError(context, e);
      return null;
    }
  }
  showInfo(context, context.tr('gateway_not_configured'));
  return null;
}

/// Payment history.
class PaymentHistoryScreen extends StatelessWidget {
  const PaymentHistoryScreen({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('payment_history'))),
      body: AsyncView<List<Payment>>(
        load: () async {
          // api.get returns dynamic, and Dart does not apply extension methods (such as .let) to dynamic values.
          final json = await api.get('/api/payments');
          return ApiItems.of(json).map(Payment.fromJson).toList();
        },
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_payments'),
        builder: (context, list, reload) => RefreshIndicator(
          onRefresh: reload,
          child: ListView.separated(
            padding: const EdgeInsets.all(RbSpace.md),
            itemCount: list.length,
            separatorBuilder: (_, _) => const SizedBox(height: 8),
            itemBuilder: (_, i) {
              final p = list[i];
              return InfoCard(
                child: Row(children: [
                  Icon(PaymentMethodPicker.icon(p.method)),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(Fmt.money(p.amount), style: const TextStyle(fontWeight: FontWeight.w700)),
                      Text('${p.ref} · ${context.tr('purpose_${p.purpose}')}', style: Theme.of(context).textTheme.bodySmall),
                    ]),
                  ),
                  StatusChip(p.status),
                ]),
              );
            },
          ),
        ),
      ),
    );
  }
}

extension Let<T> on T {
  R let<R>(R Function(T) f) => f(this);
}

class ApiItems {
  static List<Map<String, dynamic>> of(dynamic j) {
    if (j is List) return j.cast<Map<String, dynamic>>();
    if (j is Map && j['content'] is List) return (j['content'] as List).cast<Map<String, dynamic>>();
    return const [];
  }
}
