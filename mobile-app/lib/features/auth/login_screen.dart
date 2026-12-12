import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app.dart';
import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../settings/server_settings_screen.dart';
import 'register_screen.dart';

String? phoneValidator(BuildContext context, String? v) =>
    Fmt.validPhone(v ?? '') ? null : context.tr('validation_phone');

String? passwordValidator(BuildContext context, String? v) =>
    (v ?? '').length < 8 ? context.tr('validation_password') : null;

class LoginScreen extends StatefulWidget {
  const LoginScreen({super.key});
  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  final _form = GlobalKey<FormState>();
  final _phone = TextEditingController();
  final _password = TextEditingController();
  final _otp = TextEditingController();
  bool _useOtp = false;
  bool _otpSent = false;
  bool _busy = false;
  bool _hide = true;
  String? _testOtp;

  Future<void> _sendOtp() async {
    if (!Fmt.validPhone(_phone.text)) {
      _form.currentState!.validate();
      return;
    }
    setState(() => _busy = true);
    try {
      final r = await context.read<AppState>().api.post('/api/auth/otp/send', {'phone': _phone.text.trim(), 'purpose': 'LOGIN'}, null, false);
      setState(() {
        _otpSent = true;
        _testOtp = (r as Map)['testOtp'] as String?;
      });
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _login() async {
    if (!_form.currentState!.validate()) return;
    final s = context.read<AppState>();
    setState(() => _busy = true);
    try {
      final r = _useOtp
          ? await s.api.post('/api/auth/login/otp', {'phone': _phone.text.trim(), 'otp': _otp.text.trim(), 'device': s.device()}, null, false)
          : await s.api.post('/api/auth/login', {'phone': _phone.text.trim(), 'password': _password.text, 'device': s.device()}, null, false);
      await s.onLoggedIn(r as Map<String, dynamic>);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    return Scaffold(
      appBar: AppBar(actions: [
        IconButton(
          tooltip: context.tr('server_address'),
          icon: const Icon(Icons.dns_outlined),
          onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const ServerSettingsScreen())),
        ),
      ]),
      body: SafeArea(
        child: Form(
          key: _form,
          child: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
            const Align(alignment: Alignment.centerLeft, child: BrandMark(size: 56)),
            const SizedBox(height: RbSpace.lg),
            Text(context.tr('welcome_title'), style: Theme.of(context).textTheme.headlineMedium),
            const SizedBox(height: RbSpace.sm),
            Text(context.tr('welcome_subtitle'), style: Theme.of(context).textTheme.bodyLarge),
            if (s.sessionExpired) ...[
              const SizedBox(height: RbSpace.md),
              Text(context.tr('session_expired'), style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ],
            const SizedBox(height: RbSpace.xl),
            SegmentedButton<bool>(
              segments: [
                ButtonSegment(value: false, label: Text(context.tr('login_with_password'))),
                ButtonSegment(value: true, label: Text(context.tr('login_with_otp'))),
              ],
              selected: {_useOtp},
              onSelectionChanged: (v) => setState(() => _useOtp = v.first),
            ),
            const SizedBox(height: RbSpace.lg),
            TextFormField(
              key: const Key('login_phone'),
              controller: _phone,
              keyboardType: TextInputType.phone,
              maxLength: 10,
              decoration: InputDecoration(labelText: context.tr('mobile_number'), prefixText: '+91  ', counterText: ''),
              validator: (v) => phoneValidator(context, v),
            ),
            const SizedBox(height: RbSpace.md),
            if (!_useOtp)
              TextFormField(
                key: const Key('login_password'),
                controller: _password,
                obscureText: _hide,
                decoration: InputDecoration(
                  labelText: context.tr('password'),
                  suffixIcon: IconButton(
                    tooltip: context.tr(_hide ? 'show_password' : 'hide_password'),
                    icon: Icon(_hide ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                    onPressed: () => setState(() => _hide = !_hide),
                  ),
                ),
                validator: (v) => passwordValidator(context, v),
              )
            else ...[
              if (_otpSent)
                TextFormField(
                  controller: _otp,
                  keyboardType: TextInputType.number,
                  maxLength: 6,
                  decoration: InputDecoration(labelText: context.tr('otp'), counterText: ''),
                  validator: (v) => (v ?? '').trim().length < 4 ? context.tr('validation_otp') : null,
                ),
              if (_testOtp != null) TestOtpHint(code: _testOtp!),
              OutlinedButton(onPressed: _busy ? null : _sendOtp, child: Text(context.tr(_otpSent ? 'resend_otp' : 'send_otp'))),
            ],
            const SizedBox(height: RbSpace.lg),
            FilledButton(
              key: const Key('login_submit'),
              onPressed: _busy || (_useOtp && !_otpSent) ? null : _login,
              child: _busy ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.5)) : Text(context.tr('login')),
            ),
            const SizedBox(height: RbSpace.sm),
            Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
              TextButton(
                onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const ForgotPasswordScreen())),
                child: Text(context.tr('forgot_password')),
              ),
              TextButton(
                onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const RegisterScreen())),
                child: Text(context.tr('create_account')),
              ),
            ]),
            const SizedBox(height: RbSpace.lg),
            Center(child: Text(s.config.developerCredit, style: Theme.of(context).textTheme.bodySmall)),
          ]),
        ),
      ),
    );
  }
}

/// Testing build only: the backend returns the OTP so testers can continue without SMS.
class TestOtpHint extends StatelessWidget {
  const TestOtpHint({super.key, required this.code});
  final String code;
  @override
  Widget build(BuildContext context) => Container(
        margin: const EdgeInsets.only(bottom: RbSpace.md),
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(color: RbColors.warning.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(12)),
        child: Row(children: [
          const Icon(Icons.science_outlined, color: RbColors.warning),
          const SizedBox(width: 8),
          Expanded(child: Text(context.tr('test_otp_hint', {'code': code}))),
        ]),
      );
}

class ForgotPasswordScreen extends StatefulWidget {
  const ForgotPasswordScreen({super.key});
  @override
  State<ForgotPasswordScreen> createState() => _ForgotPasswordScreenState();
}

class _ForgotPasswordScreenState extends State<ForgotPasswordScreen> {
  final _form = GlobalKey<FormState>();
  final _phone = TextEditingController();
  final _otp = TextEditingController();
  final _pass = TextEditingController();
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
      final r = await context.read<AppState>().api.post('/api/auth/otp/send', {'phone': _phone.text.trim(), 'purpose': 'RESET_PASSWORD'}, null, false);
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

  Future<void> _reset() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _busy = true);
    try {
      await context.read<AppState>().api.post('/api/auth/password/reset',
          {'phone': _phone.text.trim(), 'otp': _otp.text.trim(), 'newPassword': _pass.text}, null, false);
      if (!mounted) return;
      showInfo(context, context.tr('password_reset_done'));
      Navigator.pop(context);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('forgot_password'))),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
          TextFormField(
            controller: _phone,
            keyboardType: TextInputType.phone,
            maxLength: 10,
            decoration: InputDecoration(labelText: context.tr('mobile_number'), prefixText: '+91  ', counterText: ''),
            validator: (v) => phoneValidator(context, v),
          ),
          const SizedBox(height: RbSpace.md),
          if (_sent) ...[
            if (_testOtp != null) TestOtpHint(code: _testOtp!),
            TextFormField(
              controller: _otp,
              keyboardType: TextInputType.number,
              decoration: InputDecoration(labelText: context.tr('otp')),
              validator: (v) => (v ?? '').trim().length < 4 ? context.tr('validation_otp') : null,
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _pass,
              obscureText: true,
              decoration: InputDecoration(labelText: context.tr('new_password')),
              validator: (v) => passwordValidator(context, v),
            ),
            const SizedBox(height: RbSpace.lg),
            FilledButton(onPressed: _busy ? null : _reset, child: Text(context.tr('reset_password'))),
          ] else
            FilledButton(onPressed: _busy ? null : _send, child: Text(context.tr('send_otp'))),
        ]),
      ),
    );
  }
}
