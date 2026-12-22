import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../ui/date_of_birth_field.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import 'login_screen.dart';

class RegisterScreen extends StatefulWidget {
  const RegisterScreen({super.key});
  @override
  State<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends State<RegisterScreen> {
  final _form = GlobalKey<FormState>();
  final _phone = TextEditingController();
  final _otp = TextEditingController();
  final _name = TextEditingController();
  final _email = TextEditingController();
  final _pass = TextEditingController();
  final _referral = TextEditingController();
  final _pass2 = TextEditingController();
  bool _hide = true;
  String? _gender;
  DateTime? _dob;
  bool _sent = false;
  bool _busy = false;
  Map<dynamic, dynamic>? _otpInfo;

  Future<void> _send() async {
    if (!Fmt.validPhone(_phone.text)) {
      _form.currentState!.validate();
      return;
    }
    setState(() => _busy = true);
    try {
      final r = await context.read<AppState>().api.post('/api/auth/otp/send', {'phone': _phone.text.trim(), 'purpose': 'REGISTER'}, null, false);
      setState(() {
        _sent = true;
        _otpInfo = r as Map;
      });
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _register() async {
    if (!_form.currentState!.validate()) return;
    final s = context.read<AppState>();
    setState(() => _busy = true);
    try {
      final r = await s.api.post(
          '/api/auth/register',
          {
            'phone': _phone.text.trim(),
            'otp': _otp.text.trim(),
            'fullName': _name.text.trim(),
            'password': _pass.text,
            if (_email.text.trim().isNotEmpty) 'email': _email.text.trim(),
            if (_gender != null) 'gender': _gender,
            if (_dob != null && s.config.dateOfBirth.signup != 'OFF') 'dateOfBirth': Fmt.apiDate(_dob!),
            if (_referral.text.trim().isNotEmpty) 'referralCode': _referral.text.trim(),
            'device': s.device(),
          },
          null,
          false);
      await s.onLoggedIn(r as Map<String, dynamic>);
      if (mounted) Navigator.of(context).pop(true);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final dobRule = context.watch<AppState>().config.dateOfBirth.signup;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('create_account'))),
      body: Form(
        key: _form,
        child: ListView(
            padding: const EdgeInsets.all(RbSpace.lg),
            keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
            children: [
          _StepHeader(step: _sent ? 2 : 1),
          const SizedBox(height: RbSpace.lg),
          TextFormField(
            controller: _phone,
            enabled: !_sent,
            keyboardType: TextInputType.phone,
            autofillHints: const [AutofillHints.telephoneNumberNational],
            textInputAction: TextInputAction.done,
            onFieldSubmitted: (_) => _sent ? null : _send(),
            maxLength: 10,
            decoration: InputDecoration(
                labelText: context.tr('mobile_number'),
                prefixIcon: const Icon(Icons.phone_iphone_rounded),
                prefixText: '+91  ',
                counterText: ''),
            validator: (v) => phoneValidator(context, v),
          ),
          const SizedBox(height: RbSpace.md),
          if (!_sent)
            FilledButton(onPressed: _busy ? null : _send, child: Text(context.tr('send_otp')))
          else ...[
            if (_otpInfo != null) OtpDeliveryNotice(info: _otpInfo!),
            TextFormField(
              controller: _otp,
              keyboardType: TextInputType.number,
              autofillHints: const [AutofillHints.oneTimeCode],
              textInputAction: TextInputAction.next,
              maxLength: 6,
              decoration: InputDecoration(labelText: context.tr('otp'), counterText: '', prefixIcon: const Icon(Icons.pin_outlined)),
              validator: (v) => (v ?? '').trim().length < 4 ? context.tr('validation_otp') : null,
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _name,
              textCapitalization: TextCapitalization.words,
              autofillHints: const [AutofillHints.name],
              textInputAction: TextInputAction.next,
              decoration: InputDecoration(labelText: context.tr('full_name'), prefixIcon: const Icon(Icons.person_outline_rounded)),
              validator: (v) => (v ?? '').trim().length < 2 ? context.tr('validation_name') : null,
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _email,
              keyboardType: TextInputType.emailAddress,
              autofillHints: const [AutofillHints.email],
              textInputAction: TextInputAction.next,
              decoration: InputDecoration(labelText: context.tr('email_optional'), prefixIcon: const Icon(Icons.alternate_email_rounded)),
              validator: (v) => (v ?? '').isEmpty || RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$').hasMatch(v!.trim())
                  ? null
                  : context.tr('validation_email'),
            ),
            const SizedBox(height: RbSpace.md),
            DropdownButtonFormField<String>(
              initialValue: _gender,
              decoration: InputDecoration(labelText: context.tr('gender')),
              items: ['MALE', 'FEMALE', 'OTHER']
                  .map((g) => DropdownMenuItem(value: g, child: Text(context.tr('gender_$g'))))
                  .toList(),
              onChanged: (v) => setState(() => _gender = v),
            ),
            Padding(
              padding: const EdgeInsets.only(top: 4, left: 4),
              child: Text(context.tr('gender_why'), style: Theme.of(context).textTheme.bodySmall),
            ),
            const SizedBox(height: RbSpace.md),
            if (dobRule != 'OFF') ...[
              DateOfBirthField(
                key: const Key('register_dob'),
                value: _dob,
                required: dobRule == 'REQUIRED',
                onChanged: (d) => setState(() => _dob = d),
              ),
              const SizedBox(height: RbSpace.md),
            ],
            TextFormField(
              controller: _pass,
              obscureText: _hide,
              autofillHints: const [AutofillHints.newPassword],
              textInputAction: TextInputAction.next,
              decoration: InputDecoration(
                labelText: context.tr('password'),
                helperText: context.tr('password_rule'),
                prefixIcon: const Icon(Icons.lock_outline_rounded),
                suffixIcon: IconButton(
                  tooltip: context.tr(_hide ? 'show_password' : 'hide_password'),
                  icon: Icon(_hide ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                  onPressed: () => setState(() => _hide = !_hide),
                ),
              ),
              validator: (v) => newPasswordValidator(context, v),
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _pass2,
              obscureText: _hide,
              decoration: InputDecoration(labelText: context.tr('confirm_password'), prefixIcon: const Icon(Icons.lock_reset_rounded)),
              validator: (v) => v == _pass.text ? null : context.tr('validation_password_match'),
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
                controller: _referral,
                textCapitalization: TextCapitalization.characters,
                textInputAction: TextInputAction.done,
                decoration: InputDecoration(labelText: context.tr('referral_optional'), prefixIcon: const Icon(Icons.card_giftcard_rounded))),
            const SizedBox(height: RbSpace.lg),
            FilledButton(onPressed: _busy ? null : _register, child: Text(context.tr('create_account'))),
          ],
        ]),
      ),
    );
  }
}

/// "Step 1 of 2" header so new users know how long sign-up takes.
class _StepHeader extends StatelessWidget {
  const _StepHeader({required this.step});
  final int step;
  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Text(context.tr(step == 1 ? 'register_step1' : 'register_step2'), style: Theme.of(context).textTheme.titleLarge),
      const SizedBox(height: 4),
      Text(context.tr('register_step_of', {'step': step}), style: Theme.of(context).textTheme.bodyMedium),
      const SizedBox(height: RbSpace.sm),
      Row(children: [
        for (var i = 1; i <= 2; i++) ...[
          Expanded(
            child: AnimatedContainer(
              duration: const Duration(milliseconds: 300),
              height: 6,
              decoration: BoxDecoration(
                color: i <= step ? cs.primary : cs.primary.withValues(alpha: 0.15),
                borderRadius: BorderRadius.circular(99),
              ),
            ),
          ),
          if (i == 1) const SizedBox(width: 6),
        ],
      ]),
    ]);
  }
}
