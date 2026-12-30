import 'dart:async';

import 'package:flutter/services.dart' show Clipboard, FilteringTextInputFormatter;
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app.dart';
import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/prefs.dart' show Prefs;
import '../intro/intro_screen.dart' show todaysQuote;
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../settings/server_settings_screen.dart';
import 'register_screen.dart';

String? phoneValidator(BuildContext context, String? v) =>
    Fmt.validPhone(v ?? '') ? null : context.tr('validation_phone');

String? passwordValidator(BuildContext context, String? v) =>
    (v ?? '').length < 8 ? context.tr('validation_password') : null;

/// Rule for a new password (same as the server): 8 to 72 characters with at least one letter and one number.
String? newPasswordValidator(BuildContext context, String? v) {
  final s = v ?? '';
  if (s.length < 8 || s.length > 72) return context.tr('validation_password');
  if (!RegExp(r'[A-Za-z]').hasMatch(s) || !RegExp(r'[0-9]').hasMatch(s)) return context.tr('validation_password_strength');
  return null;
}

/// Welcome + sign in. One screen for every mobile user: the backend role decides where they land
/// (Customer home or Driver dashboard). No role choice is offered here.
/// [returnOnSuccess]: opened from a guest's protected action; closes itself with `true` after sign-in.
class LoginScreen extends StatefulWidget {
  const LoginScreen({super.key, this.returnOnSuccess = false});
  final bool returnOnSuccess;
  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  final _form = GlobalKey<FormState>();
  final _phone = TextEditingController();
  final _password = TextEditingController();
  bool _useOtp = false;
  bool _busy = false;
  bool _hide = true;

  void _done() {
    if (widget.returnOnSuccess && mounted) Navigator.of(context).pop(true);
  }

  Future<void> _submit() async {
    if (!_form.currentState!.validate()) return;
    if (_useOtp) {
      final ok = await Navigator.of(context).push<bool>(
          MaterialPageRoute(builder: (_) => OtpVerifyScreen(phone: _phone.text.trim(), purpose: 'LOGIN')));
      if (ok == true) _done();
      return;
    }
    final s = context.read<AppState>();
    setState(() => _busy = true);
    try {
      final r = await s.api.post('/api/auth/login', {'phone': _phone.text.trim(), 'password': _password.text, 'device': s.device()}, null, false);
      await s.onLoggedIn(r as Map<String, dynamic>);
      _done();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _register() async {
    final ok = await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => const RegisterScreen()));
    if (ok == true) _done();
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final t = Theme.of(context).textTheme;
    final cs = Theme.of(context).colorScheme;
    return Scaffold(
      body: Form(
        key: _form,
        child: CustomScrollView(keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag, slivers: [
          SliverToBoxAdapter(child: _WelcomeHeader(closable: widget.returnOnSuccess)),
          SliverToBoxAdapter(
            child: Container(
                padding: const EdgeInsets.fromLTRB(RbSpace.lg, 0, RbSpace.lg, 0),
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  Text(context.tr('signin_title'), style: t.titleLarge),
                  const SizedBox(height: 4),
                  Text(context.tr('signin_subtitle'), style: t.bodyMedium),
                  if (s.sessionExpired) ...[
                    const SizedBox(height: RbSpace.md),
                    _Notice(icon: Icons.timer_off_outlined, text: context.tr('session_expired'), color: cs.error),
                  ],
                  const SizedBox(height: RbSpace.lg),
                  _ModeSwitch(
                    otp: _useOtp,
                    onChanged: (v) => setState(() => _useOtp = v),
                  ),
                  const SizedBox(height: RbSpace.md),
                  TextFormField(
                    key: const Key('login_phone'),
                    controller: _phone,
                    keyboardType: TextInputType.phone,
                    autofillHints: const [AutofillHints.telephoneNumberNational],
                    inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                    textInputAction: _useOtp ? TextInputAction.done : TextInputAction.next,
                    onFieldSubmitted: (_) => _useOtp ? _submit() : null,
                    maxLength: 10,
                    decoration: InputDecoration(
                      labelText: context.tr('mobile_number'),
                      prefixIcon: const Icon(Icons.phone_iphone_rounded),
                      prefixText: '+91  ',
                      counterText: '',
                    ),
                    validator: (v) => phoneValidator(context, v),
                  ),
                  const SizedBox(height: RbSpace.md),
                  AnimatedSize(
                    duration: const Duration(milliseconds: 220),
                    curve: Curves.easeOut,
                    child: _useOtp
                        ? _Notice(icon: Icons.sms_outlined, text: context.tr('otp_explain'), color: cs.primary)
                        : Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                            TextFormField(
                              key: const Key('login_password'),
                              controller: _password,
                              obscureText: _hide,
                              autofillHints: const [AutofillHints.password],
                              textInputAction: TextInputAction.done,
                              onFieldSubmitted: (_) => _submit(),
                              decoration: InputDecoration(
                                labelText: context.tr('password'),
                                prefixIcon: const Icon(Icons.lock_outline_rounded),
                                suffixIcon: IconButton(
                                  tooltip: context.tr(_hide ? 'show_password' : 'hide_password'),
                                  icon: Icon(_hide ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                                  onPressed: () => setState(() => _hide = !_hide),
                                ),
                              ),
                              validator: (v) => passwordValidator(context, v),
                            ),
                            Align(
                              alignment: Alignment.centerRight,
                              child: TextButton(
                                onPressed: () =>
                                    Navigator.push(context, MaterialPageRoute(builder: (_) => const ForgotPasswordScreen())),
                                child: Text(context.tr('forgot_password')),
                              ),
                            ),
                          ]),
                  ),
                  const SizedBox(height: RbSpace.sm),
                  FilledButton(
                    key: const Key('login_submit'),
                    onPressed: _busy ? null : _submit,
                    child: _busy
                        ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.5, color: Colors.white))
                        : Text(context.tr(_useOtp ? 'get_otp' : 'sign_in')),
                  ),
                  const SizedBox(height: RbSpace.md),
                  // Customer booking off: new accounts start from Driver sign-up on the first screen.
                  if (s.config.customerBooking) Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                    Flexible(child: Text(context.tr('new_here'), style: t.bodyMedium)),
                    TextButton(onPressed: _register, child: Text(context.tr('create_account'))),
                  ]),
                  if (!widget.returnOnSuccess) ...[
                    const SizedBox(height: RbSpace.sm),
                    Row(children: [
                      const Expanded(child: Divider()),
                      Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 12),
                        child: Text(context.tr('or'), style: t.bodySmall),
                      ),
                      const Expanded(child: Divider()),
                    ]),
                    const SizedBox(height: RbSpace.md),
                    OutlinedButton.icon(
                      key: const Key('guest_continue'),
                      onPressed: () => context.read<AppState>().enterGuest(),
                      icon: const Icon(Icons.explore_outlined),
                      label: Text(context.tr('explore_as_guest')),
                    ),
                    const SizedBox(height: 6),
                    Text(context.tr('guest_explain'), textAlign: TextAlign.center, style: t.bodySmall),
                  ],
                  const SizedBox(height: RbSpace.lg),
                  // Server address entry only in local builds (no built-in https server). Hosted builds have the
                  // address built in, so customers never see it.
                  if (showServerSettings)
                    Center(
                      child: TextButton.icon(
                        key: const Key('server_settings_link'),
                        style: TextButton.styleFrom(foregroundColor: cs.outline),
                        onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const ServerSettingsScreen())),
                        icon: const Icon(Icons.dns_outlined, size: 18),
                        label: Text(context.tr('testing_server_link'), style: t.bodySmall),
                      ),
                    ),
                  const SizedBox(height: RbSpace.lg),
                ]),
              ),
          ),
        ]),
      ),
    );
  }
}

/// Brand header: logo, name, promise and the three services.
class _WelcomeHeader extends StatelessWidget {
  const _WelcomeHeader({required this.closable});
  final bool closable;

  @override
  Widget build(BuildContext context) {
    final accent = context.watch<AppState>().accent.color;
    final booking = context.watch<AppState>().config.customerBooking;
    final top = MediaQuery.paddingOf(context).top;
    // The rounded "lip" at the bottom is part of the header, so the form below needs no
    // painted offset (an offset would hide buttons from taps after scrolling).
    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [RbColors.ink, Color.lerp(RbColors.ink, accent, 0.45)!],
        ),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Padding(
          padding: EdgeInsets.fromLTRB(RbSpace.lg, top + RbSpace.md, RbSpace.lg, RbSpace.xl),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          const BrandMark(size: 44),
          const SizedBox(width: 12),
          const Expanded(
            child: Text('RideBooking',
                style: TextStyle(color: Colors.white, fontSize: 22, fontWeight: FontWeight.w800, letterSpacing: -0.4)),
          ),
          if (closable)
            IconButton(
              tooltip: context.tr('close'),
              color: Colors.white,
              icon: const Icon(Icons.close_rounded),
              onPressed: () => Navigator.of(context).pop(false),
            ),
        ]),
        const SizedBox(height: RbSpace.lg),
        Text(context.tr(booking ? 'welcome_title' : 'launch_welcome_title'),
            style: const TextStyle(color: Colors.white, fontSize: 28, height: 1.15, fontWeight: FontWeight.w800, letterSpacing: -0.6)),
        const SizedBox(height: RbSpace.sm),
        if (booking) Text(context.tr('welcome_subtitle'), style: const TextStyle(color: Color(0xFFD5DEEA), fontSize: 15, height: 1.4)),
        const SizedBox(height: RbSpace.sm),
        Text('“${todaysQuote(context)}”',
            key: const Key('login_quote'),
            style: const TextStyle(color: Color(0xFFF1E9DA), fontSize: 14, height: 1.4, fontStyle: FontStyle.italic)),
        const SizedBox(height: RbSpace.md),
        if (booking) Wrap(spacing: 8, runSpacing: 8, children: const [
          _ServicePill(icon: Icons.directions_bus_filled_rounded, label: 'BookTheBus', color: RbService.bus),
          _ServicePill(icon: Icons.groups_2_rounded, label: 'FriendlyRide', color: RbService.friendly),
          _ServicePill(icon: Icons.two_wheeler_rounded, label: 'LocalRide', color: RbService.local),
        ]),
          ]),
        ),
        Container(
          height: 28,
          decoration: BoxDecoration(
            color: Theme.of(context).scaffoldBackgroundColor,
            borderRadius: const BorderRadius.vertical(top: Radius.circular(28)),
          ),
        ),
      ]),
    );
  }
}

class _ServicePill extends StatelessWidget {
  const _ServicePill({required this.icon, required this.label, required this.color});
  final IconData icon;
  final String label;
  final Color color;
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
        decoration: BoxDecoration(
          color: Colors.white.withValues(alpha: 0.10),
          borderRadius: BorderRadius.circular(99),
          border: Border.all(color: Colors.white.withValues(alpha: 0.14)),
        ),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          Icon(icon, size: 16, color: Color.lerp(color, Colors.white, 0.35)),
          const SizedBox(width: 6),
          Text(label, style: const TextStyle(color: Colors.white, fontSize: 12.5, fontWeight: FontWeight.w600)),
        ]),
      );
}

/// Password / OTP switch drawn as one pill with a sliding highlight.
class _ModeSwitch extends StatelessWidget {
  const _ModeSwitch({required this.otp, required this.onChanged});
  final bool otp;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    final dark = Theme.of(context).brightness == Brightness.dark;
    Widget seg(bool value, IconData icon, String label) => Expanded(
          child: Semantics(
            button: true,
            selected: otp == value,
            child: InkWell(
              borderRadius: BorderRadius.circular(12),
              onTap: () => onChanged(value),
              child: AnimatedContainer(
                duration: const Duration(milliseconds: 200),
                height: 44,
                decoration: BoxDecoration(
                  color: otp == value ? (dark ? RbColors.cardDark : Colors.white) : Colors.transparent,
                  borderRadius: BorderRadius.circular(12),
                  boxShadow: otp == value ? RbShadow.card(context) : const [],
                ),
                child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  Icon(icon, size: 18, color: otp == value ? cs.primary : cs.outline),
                  const SizedBox(width: 6),
                  Flexible(
                    child: Text(label,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(fontWeight: FontWeight.w700, color: otp == value ? null : cs.outline)),
                  ),
                ]),
              ),
            ),
          ),
        );
    return Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(
        color: dark ? const Color(0xFF162234) : const Color(0xFFECE9E1),
        borderRadius: BorderRadius.circular(16),
      ),
      child: Row(children: [
        seg(false, Icons.password_rounded, context.tr('login_with_password')),
        seg(true, Icons.sms_outlined, context.tr('login_with_otp')),
      ]),
    );
  }
}

class _Notice extends StatelessWidget {
  const _Notice({required this.icon, required this.text, required this.color});
  final IconData icon;
  final String text;
  final Color color;
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(color: color.withValues(alpha: 0.10), borderRadius: BorderRadius.circular(14)),
        child: Row(children: [
          Icon(icon, color: color, size: 20),
          const SizedBox(width: 10),
          Expanded(child: Text(text)),
        ]),
      );
}

/// Enter the 6-digit code sent by SMS. Sends the code on open, verifies automatically when 6 digits are typed,
/// and allows "Resend" after a 30-second countdown.
class OtpVerifyScreen extends StatefulWidget {
  const OtpVerifyScreen({super.key, required this.phone, this.purpose = 'LOGIN'});
  final String phone;
  final String purpose;
  @override
  State<OtpVerifyScreen> createState() => _OtpVerifyScreenState();
}

class _OtpVerifyScreenState extends State<OtpVerifyScreen> {
  static const _wait = 30;
  final _code = TextEditingController();
  final _focus = FocusNode();
  Timer? _timer;
  int _left = 0;
  bool _sending = false;
  bool _verifying = false;
  Map<dynamic, dynamic>? _otpInfo;
  String? _error;

  @override
  void initState() {
    super.initState();
    _send();
    // Autofocus alone runs during the page transition, while Android is still closing the keyboard
    // from the phone field, so the boxes ended up focused with no keyboard. Open it once the page is in.
    Future<void>.delayed(const Duration(milliseconds: 450), () {
      if (mounted) showOtpKeyboard(_focus);
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    _code.dispose();
    _focus.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      final r = await context.read<AppState>().api.post('/api/auth/otp/send', {'phone': widget.phone, 'purpose': widget.purpose}, null, false);
      if (!mounted) return;
      setState(() {
        _otpInfo = r as Map;
        _left = _wait;
      });
      _timer?.cancel();
      _timer = Timer.periodic(const Duration(seconds: 1), (t) {
        if (!mounted || _left <= 1) t.cancel();
        if (mounted) setState(() => _left = _left > 0 ? _left - 1 : 0);
      });
    } catch (e) {
      if (mounted) setState(() => _error = errorText(context, e));
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _verify() async {
    final code = _code.text.trim();
    if (code.length < 6) {
      setState(() => _error = context.tr('validation_otp'));
      return;
    }
    final s = context.read<AppState>();
    setState(() {
      _verifying = true;
      _error = null;
    });
    try {
      final r = await s.api.post('/api/auth/login/otp', {'phone': widget.phone, 'otp': code, 'device': s.device()}, null, false);
      await s.onLoggedIn(r as Map<String, dynamic>);
      if (mounted) Navigator.of(context).pop(true);
    } catch (e) {
      if (mounted) setState(() => _error = errorText(context, e));
    } finally {
      if (mounted) setState(() => _verifying = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).textTheme;
    final cs = Theme.of(context).colorScheme;
    return Scaffold(
      appBar: AppBar(),
      body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        Container(
          width: 64,
          height: 64,
          alignment: Alignment.center,
          decoration: BoxDecoration(color: cs.primary.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(20)),
          child: Icon(Icons.mark_email_unread_outlined, color: cs.primary, size: 30),
        ),
        const SizedBox(height: RbSpace.lg),
        Text(context.tr('otp_title'), style: t.headlineMedium),
        const SizedBox(height: RbSpace.sm),
        Text(context.tr('otp_sent_to', {'phone': '+91 ${widget.phone}'}), style: t.bodyLarge),
        const SizedBox(height: RbSpace.lg),
        if (_otpInfo != null) OtpDeliveryNotice(info: _otpInfo!),
        OtpBoxes(
          controller: _code,
          focusNode: _focus,
          hasError: _error != null,
          onCompleted: (_) => _verify(),
        ),
        Align(
          alignment: Alignment.centerRight,
          child: TextButton.icon(
            key: const Key('otp_paste'),
            onPressed: () => pasteOtp(_code, (_) => _verify()),
            icon: const Icon(Icons.content_paste_rounded, size: 18),
            label: Text(context.tr('paste_code')),
          ),
        ),
        if (_error != null) ...[
          Text(_error!, style: TextStyle(color: cs.error)),
        ],
        const SizedBox(height: RbSpace.md),
        FilledButton(
          key: const Key('otp_verify'),
          onPressed: _verifying ? null : _verify,
          child: _verifying
              ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.5, color: Colors.white))
              : Text(context.tr('verify_and_continue')),
        ),
        const SizedBox(height: RbSpace.md),
        Center(
          child: _left > 0
              ? Text(context.tr('resend_in', {'seconds': _left}), style: t.bodyMedium)
              : TextButton.icon(
                  onPressed: _sending ? null : _send,
                  icon: const Icon(Icons.refresh_rounded),
                  label: Text(context.tr('resend_otp')),
                ),
        ),
        Center(
          child: TextButton(onPressed: () => Navigator.pop(context), child: Text(context.tr('change_number'))),
        ),
      ]),
    );
  }
}

/// Six boxes for a one-time code, backed by one hidden text field (works with SMS autofill and paste).
class OtpBoxes extends StatelessWidget {
  const OtpBoxes({super.key, required this.controller, required this.focusNode, this.onCompleted, this.hasError = false});
  final TextEditingController controller;
  final FocusNode focusNode;
  final ValueChanged<String>? onCompleted;
  final bool hasError;

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    final dark = Theme.of(context).brightness == Brightness.dark;
    return Semantics(
      label: context.tr('otp'),
      textField: true,
      child: Stack(children: [
        // The boxes only draw the code. Taps go to the invisible text field on top, so Flutter opens
        // (and after Back, reopens) the number keyboard through its normal text-input path.
        Positioned.fill(
          child: IgnorePointer(
            child: ListenableBuilder(
              listenable: Listenable.merge([controller, focusNode]),
              builder: (context, _) {
                final v = controller.text;
                return Row(children: [
                  for (var i = 0; i < 6; i++) ...[
                    Expanded(
                      child: AnimatedContainer(
                        duration: const Duration(milliseconds: 150),
                        height: 56,
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: dark ? const Color(0xFF162234) : Colors.white,
                          borderRadius: BorderRadius.circular(14),
                          border: Border.all(
                            width: (focusNode.hasFocus && i == v.length) ? 2 : 1,
                            color: hasError
                                ? cs.error
                                : (focusNode.hasFocus && i == v.length)
                                    ? cs.primary
                                    : (dark ? const Color(0xFF26354A) : const Color(0xFFE3E0D7)),
                          ),
                        ),
                        child: Text(i < v.length ? v[i] : '',
                            style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w800)),
                      ),
                    ),
                    if (i < 5) const SizedBox(width: 8),
                  ],
                ]);
              },
            ),
          ),
        ),
        SizedBox(
          height: 56,
          child: Opacity(
            opacity: 0,
            child: TextField(
            key: const Key('otp_field'),
            controller: controller,
            focusNode: focusNode,
            autofocus: true,
            keyboardType: TextInputType.number,
            autofillHints: const [AutofillHints.oneTimeCode],
            // Keyboard not on screen although the field has focus (closed with Back): re-attach it.
            onTap: () {
              if (MediaQuery.viewInsetsOf(context).bottom == 0) showOtpKeyboard(focusNode);
            },
            maxLength: 6,
            decoration: const InputDecoration(counterText: '', border: InputBorder.none, filled: false),
            onChanged: (v) {
              final digits = v.replaceAll(RegExp(r'[^0-9]'), '');
              if (digits != v) controller.text = digits;
              if (digits.length == 6) onCompleted?.call(digits);
            },
          ),
          ),
        ),
      ]),
    );
  }
}

/// Opens the number keyboard for the hidden OTP field. requestFocus() alone does nothing when the field
/// already has focus but the keyboard was closed (for example with the Back button).
void showOtpKeyboard(FocusNode node) {
  if (!node.hasFocus) {
    node.requestFocus();
    return;
  }
  // Re-attach the field: showing the keyboard without a live text connection gave a letter keyboard
  // whose key presses never reached the boxes.
  node.unfocus();
  WidgetsBinding.instance.addPostFrameCallback((_) => node.requestFocus());
  WidgetsBinding.instance.ensureVisualUpdate();
}

/// Puts a code copied from an SMS into the OTP boxes (first 6 digits found).
Future<void> pasteOtp(TextEditingController c, ValueChanged<String>? onCompleted) async {
  final data = await Clipboard.getData(Clipboard.kTextPlain);
  final digits = (data?.text ?? '').replaceAll(RegExp(r'[^0-9]'), '');
  if (digits.length < 6) return;
  c.text = digits.substring(0, 6);
  onCompleted?.call(c.text);
}

/// Server address entry on the login screen: only for local builds (built-in address is not https).
bool get showServerSettings => !Prefs.defaultServer.startsWith('https://');

/// What the server said about the code it created. Says "sent" only when a real SMS went out. When no SMS was
/// sent it asks for the code the person was given, with no environment wording. Only a local testing server
/// returns the code itself.
class OtpDeliveryNotice extends StatelessWidget {
  const OtpDeliveryNotice({super.key, required this.info});
  final Map<dynamic, dynamic> info;

  /// Translation key and values for [info]; null when a real SMS was sent (the normal screen text is enough).
  static (String, Map<String, String>)? message(Map<dynamic, dynamic> info) {
    final code = info['testOtp'];
    if (code is String && code.isNotEmpty) return ('test_otp_hint', {'code': code});
    if (info['sent'] == true) return null;
    if (info['delivery'] == 'TEST') return ('otp_dev_test_mode', const {});
    if (info['delivery'] == 'LOG') return ('otp_dev_log_mode', const {});
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final m = message(info);
    if (m == null) return const SizedBox.shrink();
    return Container(
      margin: const EdgeInsets.only(bottom: RbSpace.md),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(color: RbColors.warning.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(12)),
      child: Row(children: [
        const Icon(Icons.science_outlined, color: RbColors.warning),
        const SizedBox(width: 8),
        Expanded(child: Text(context.tr(m.$1, m.$2))),
      ]),
    );
  }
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
  bool _hideNew = true;
  Map<dynamic, dynamic>? _otpInfo;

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
        _otpInfo = r as Map;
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
        child: ListView(
            padding: const EdgeInsets.all(RbSpace.lg),
            keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
            children: [
          Text(context.tr('forgot_password_help'), style: Theme.of(context).textTheme.bodyMedium),
          const SizedBox(height: RbSpace.md),
          TextFormField(
            controller: _phone,
            keyboardType: TextInputType.phone,
            autofillHints: const [AutofillHints.telephoneNumberNational],
            maxLength: 10,
            enabled: !_sent,
            decoration: InputDecoration(
                labelText: context.tr('mobile_number'), prefixText: '+91  ', counterText: '', prefixIcon: const Icon(Icons.phone_iphone_rounded)),
            validator: (v) => phoneValidator(context, v),
          ),
          const SizedBox(height: RbSpace.md),
          if (_sent) ...[
            if (_otpInfo != null) OtpDeliveryNotice(info: _otpInfo!),
            TextFormField(
              controller: _otp,
              keyboardType: TextInputType.number,
              autofillHints: const [AutofillHints.oneTimeCode],
              maxLength: 6,
              decoration: InputDecoration(labelText: context.tr('otp'), counterText: '', prefixIcon: const Icon(Icons.pin_outlined)),
              validator: (v) => (v ?? '').trim().length < 4 ? context.tr('validation_otp') : null,
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _pass,
              obscureText: _hideNew,
              decoration: InputDecoration(
                labelText: context.tr('new_password'),
                prefixIcon: const Icon(Icons.lock_outline_rounded),
                suffixIcon: IconButton(
                  tooltip: context.tr(_hideNew ? 'show_password' : 'hide_password'),
                  icon: Icon(_hideNew ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                  onPressed: () => setState(() => _hideNew = !_hideNew),
                ),
              ),
              validator: (v) => newPasswordValidator(context, v),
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
