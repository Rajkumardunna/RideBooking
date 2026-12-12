import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app.dart';
import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../bus/bus_account_screens.dart';
import '../payment/payment_screens.dart';
import '../settings/server_settings_screen.dart';
import '../support/sos_screen.dart';
import '../support/support_home_screen.dart';

class ProfileScreen extends StatelessWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final u = s.user;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('nav_profile'))),
      body: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
        if (u != null)
          InfoCard(
            onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const EditProfileScreen())),
            child: Row(children: [
              CircleAvatar(radius: 28, child: Text(u.fullName.isEmpty ? '?' : u.fullName[0].toUpperCase())),
              const SizedBox(width: 14),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(u.fullName, style: Theme.of(context).textTheme.titleMedium),
                  Text('+91 ${u.phone}'),
                  if (u.referralCode != null)
                    Text(context.tr('referral_code', {'code': u.referralCode}), style: Theme.of(context).textTheme.bodySmall),
                ]),
              ),
              const Icon(Icons.edit_outlined),
            ]),
          ),
        const SizedBox(height: RbSpace.md),
        Card(
          child: SwitchListTile(
            secondary: const Icon(Icons.local_taxi_outlined),
            title: Text(context.tr('driver_mode')),
            subtitle: Text(context.tr('driver_mode_help')),
            value: s.driverMode,
            onChanged: (v) => s.setDriverMode(v),
          ),
        ),
        SectionTitle(context.tr('settings')),
        Card(
          child: Column(children: [
            ListTile(
              leading: const Icon(Icons.translate_rounded),
              title: Text(context.tr('language')),
              subtitle: Text(AppStrings.nativeNames[s.locale.languageCode] ?? s.locale.languageCode),
              onTap: () => _pickLanguage(context),
            ),
            ListTile(
              leading: const Icon(Icons.dark_mode_outlined),
              title: Text(context.tr('theme')),
              subtitle: Text(context.tr('theme_${s.prefs.themeMode}')),
              onTap: () => _pickTheme(context),
            ),
            ListTile(
              leading: Icon(Icons.palette_outlined, color: s.accent.color),
              title: Text(context.tr('accent_colour')),
              subtitle: Wrap(spacing: 10, children: [
                for (final a in Accent.values)
                  Semantics(
                    button: true,
                    selected: a == s.accent,
                    label: context.tr('accent_${a.apiName}'),
                    child: InkWell(
                      onTap: () => s.setAccent(a),
                      customBorder: const CircleBorder(),
                      child: Container(
                        margin: const EdgeInsets.only(top: 8),
                        width: 34,
                        height: 34,
                        decoration: BoxDecoration(
                          color: a.color,
                          shape: BoxShape.circle,
                          border: Border.all(width: 3, color: a == s.accent ? Theme.of(context).colorScheme.onSurface : Colors.transparent),
                        ),
                      ),
                    ),
                  ),
              ]),
            ),
            ListTile(
              leading: const Icon(Icons.dns_outlined),
              title: Text(context.tr('server_address')),
              subtitle: Text(s.prefs.serverUrl),
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const ServerSettingsScreen())),
            ),
          ]),
        ),
        SectionTitle(context.tr('account')),
        Card(
          child: Column(children: [
            ListTile(
              leading: const Icon(Icons.receipt_long_outlined),
              title: Text(context.tr('payment_history')),
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const PaymentHistoryScreen())),
            ),
            ListTile(
              leading: const Icon(Icons.people_outline),
              title: Text(context.tr('saved_passengers')),
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const SavedPassengersScreen())),
            ),
            ListTile(
              leading: const Icon(Icons.stars_outlined),
              title: Text(context.tr('reward_points')),
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const LoyaltyScreen())),
            ),
            ListTile(
              leading: const Icon(Icons.devices_outlined),
              title: Text(context.tr('devices')),
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const SessionsScreen())),
            ),
            ListTile(
              leading: const Icon(Icons.password_rounded),
              title: Text(context.tr('change_password')),
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const ChangePasswordScreen())),
            ),
            ListTile(
              leading: const Icon(Icons.shield_outlined),
              title: Text(context.tr('safety_title')),
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const SosScreen())),
            ),
            ListTile(
              leading: const Icon(Icons.support_agent_rounded),
              title: Text(context.tr('support')),
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const SupportHomeScreen())),
            ),
            ListTile(
              leading: const Icon(Icons.info_outline_rounded),
              title: Text(context.tr('about')),
              onTap: () => showAbout(context),
            ),
            ListTile(
              leading: const Icon(Icons.logout_rounded),
              title: Text(context.tr('logout')),
              onTap: () => s.logout(),
            ),
            ListTile(
              leading: Icon(Icons.delete_forever_outlined, color: Theme.of(context).colorScheme.error),
              title: Text(context.tr('delete_account'), style: TextStyle(color: Theme.of(context).colorScheme.error)),
              onTap: () => _deleteAccount(context),
            ),
          ]),
        ),
        const SizedBox(height: RbSpace.lg),
        Center(child: Text(s.config.developerCredit, style: Theme.of(context).textTheme.bodySmall)),
        const SizedBox(height: 80),
      ]),
    );
  }

  static void showAbout(BuildContext context) {
    final s = context.read<AppState>();
    showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        icon: const BrandMark(size: 48),
        title: const Text('RideBokking'),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          Text(ctx.tr('about_text')),
          const SizedBox(height: 12),
          Text('${ctx.tr('version')} 0.1.0 (${ctx.tr('testing_badge')})'),
          const SizedBox(height: 12),
          Text(s.config.developerCredit, style: const TextStyle(fontWeight: FontWeight.w700)),
        ]),
        actions: [TextButton(onPressed: () => Navigator.pop(ctx), child: Text(ctx.tr('ok')))],
      ),
    );
  }

  void _pickLanguage(BuildContext context) {
    final s = context.read<AppState>();
    showModalBottomSheet<void>(
      context: context,
      builder: (ctx) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          for (final l in AppStrings.supportedLanguages)
            ListTile(
              key: Key('lang_$l'),
              title: Text(AppStrings.nativeNames[l] ?? l),
              trailing: s.locale.languageCode == l ? const Icon(Icons.check) : null,
              onTap: () {
                s.setLanguage(l);
                Navigator.pop(ctx);
              },
            ),
        ]),
      ),
    );
  }

  void _pickTheme(BuildContext context) {
    final s = context.read<AppState>();
    showModalBottomSheet<void>(
      context: context,
      builder: (ctx) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          for (final m in ['SYSTEM', 'LIGHT', 'DARK'])
            ListTile(
              title: Text(ctx.tr('theme_$m')),
              trailing: s.prefs.themeMode == m ? const Icon(Icons.check) : null,
              onTap: () {
                s.setTheme(m);
                Navigator.pop(ctx);
              },
            ),
        ]),
      ),
    );
  }

  Future<void> _deleteAccount(BuildContext context) async {
    final s = context.read<AppState>();
    if (!await confirm(context, context.tr('delete_account'), context.tr('delete_account_warning'))) return;
    if (!context.mounted) return;
    final pw = await promptText(context, title: context.tr('enter_password'));
    if (pw == null || !context.mounted) return;
    try {
      await s.api.delete('/api/me', {'password': pw, 'reason': 'Deleted from app'});
      await s.logout();
    } catch (e) {
      if (context.mounted) showError(context, e);
    }
  }
}

class EditProfileScreen extends StatefulWidget {
  const EditProfileScreen({super.key});
  @override
  State<EditProfileScreen> createState() => _EditProfileScreenState();
}

class _EditProfileScreenState extends State<EditProfileScreen> {
  final _form = GlobalKey<FormState>();
  late final UserView u = context.read<AppState>().user!;
  late final _name = TextEditingController(text: u.fullName);
  late final _email = TextEditingController(text: u.email ?? '');
  late String? _gender = u.gender;
  bool _busy = false;

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    final s = context.read<AppState>();
    setState(() => _busy = true);
    try {
      await s.api.put('/api/me', {'fullName': _name.text.trim(), 'email': _email.text.trim(), 'gender': ?_gender});
      await s.refreshMe();
      if (mounted) Navigator.pop(context);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('edit_profile'))),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
          TextFormField(
            controller: _name,
            decoration: InputDecoration(labelText: context.tr('full_name')),
            validator: (v) => (v ?? '').trim().length < 2 ? context.tr('validation_name') : null,
          ),
          const SizedBox(height: RbSpace.md),
          TextFormField(
            controller: _email,
            decoration: InputDecoration(labelText: context.tr('email_optional')),
            validator: (v) => (v ?? '').isEmpty || RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$').hasMatch(v!.trim())
                ? null
                : context.tr('validation_email'),
          ),
          const SizedBox(height: RbSpace.md),
          DropdownButtonFormField<String>(
            initialValue: _gender,
            decoration: InputDecoration(labelText: context.tr('gender')),
            items: ['MALE', 'FEMALE', 'OTHER'].map((g) => DropdownMenuItem(value: g, child: Text(context.tr('gender_$g')))).toList(),
            onChanged: (v) => setState(() => _gender = v),
          ),
          const SizedBox(height: RbSpace.lg),
          FilledButton(onPressed: _busy ? null : _save, child: Text(context.tr('save'))),
        ]),
      ),
    );
  }
}

class ChangePasswordScreen extends StatefulWidget {
  const ChangePasswordScreen({super.key});
  @override
  State<ChangePasswordScreen> createState() => _ChangePasswordScreenState();
}

class _ChangePasswordScreenState extends State<ChangePasswordScreen> {
  final _form = GlobalKey<FormState>();
  final _old = TextEditingController();
  final _new = TextEditingController();
  bool _busy = false;

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _busy = true);
    try {
      await context.read<AppState>().api.put('/api/me/password', {'currentPassword': _old.text, 'newPassword': _new.text});
      if (!mounted) return;
      showInfo(context, context.tr('password_changed'));
      Navigator.pop(context);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.tr('change_password'))),
        body: Form(
          key: _form,
          child: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
            TextFormField(
              controller: _old,
              obscureText: true,
              decoration: InputDecoration(labelText: context.tr('current_password')),
              validator: (v) => (v ?? '').isEmpty ? context.tr('validation_required') : null,
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _new,
              obscureText: true,
              decoration: InputDecoration(labelText: context.tr('new_password')),
              validator: (v) => (v ?? '').length < 8 ? context.tr('validation_password') : null,
            ),
            const SizedBox(height: RbSpace.lg),
            FilledButton(onPressed: _busy ? null : _save, child: Text(context.tr('save'))),
          ]),
        ),
      );
}

/// Device history: every login with device, IP and last use. Other devices can be logged out.
class SessionsScreen extends StatelessWidget {
  const SessionsScreen({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('devices'))),
      body: AsyncView<List<Map<String, dynamic>>>(
        load: () async => ((await api.get('/api/me/sessions')) as List).cast<Map<String, dynamic>>(),
        builder: (context, list, reload) => ListView(
          padding: const EdgeInsets.all(RbSpace.md),
          children: [
            for (final s in list)
              Card(
                child: ListTile(
                  leading: Icon(s['platform'] == 'IOS' ? Icons.phone_iphone : Icons.phone_android),
                  title: Text('${s['deviceName'] ?? context.tr('unknown_device')}${s['current'] == true ? ' · ${context.tr('this_device')}' : ''}'),
                  subtitle: Text('${s['ipAddress'] ?? '-'} · ${Fmt.dateTime(toDate(s['lastSeenAt']))}'),
                  trailing: s['active'] == true && s['current'] != true
                      ? TextButton(
                          onPressed: () async {
                            await api.delete('/api/me/sessions/${s['id']}');
                            await reload();
                          },
                          child: Text(context.tr('log_out_device')),
                        )
                      : StatusChip(s['active'] == true ? 'ACTIVE' : 'ENDED'),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
