import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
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
  String? _gender;
  bool _sent = false;
  bool _busy = false;
  String? _testOtp;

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
        _testOtp = (r as Map)['testOtp'] as String?;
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
            if (_referral.text.trim().isNotEmpty) 'referralCode': _referral.text.trim(),
            'device': s.device(),
          },
          null,
          false);
      await s.onLoggedIn(r as Map<String, dynamic>);
      if (mounted) Navigator.of(context).popUntil((r) => r.isFirst);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('create_account'))),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
          TextFormField(
            controller: _phone,
            enabled: !_sent,
            keyboardType: TextInputType.phone,
            maxLength: 10,
            decoration: InputDecoration(labelText: context.tr('mobile_number'), prefixText: '+91  ', counterText: ''),
            validator: (v) => phoneValidator(context, v),
          ),
          const SizedBox(height: RbSpace.md),
          if (!_sent)
            FilledButton(onPressed: _busy ? null : _send, child: Text(context.tr('send_otp')))
          else ...[
            if (_testOtp != null) TestOtpHint(code: _testOtp!),
            TextFormField(
              controller: _otp,
              keyboardType: TextInputType.number,
              maxLength: 6,
              decoration: InputDecoration(labelText: context.tr('otp'), counterText: ''),
              validator: (v) => (v ?? '').trim().length < 4 ? context.tr('validation_otp') : null,
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _name,
              textCapitalization: TextCapitalization.words,
              decoration: InputDecoration(labelText: context.tr('full_name')),
              validator: (v) => (v ?? '').trim().length < 2 ? context.tr('validation_name') : null,
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _email,
              keyboardType: TextInputType.emailAddress,
              decoration: InputDecoration(labelText: context.tr('email_optional')),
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
            TextFormField(
              controller: _pass,
              obscureText: true,
              decoration: InputDecoration(labelText: context.tr('password')),
              validator: (v) => passwordValidator(context, v),
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(controller: _referral, decoration: InputDecoration(labelText: context.tr('referral_optional'))),
            const SizedBox(height: RbSpace.lg),
            FilledButton(onPressed: _busy ? null : _register, child: Text(context.tr('create_account'))),
          ],
        ]),
      ),
    );
  }
}
