import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app.dart';
import '../../core/app_state.dart';
import '../../core/app_update.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/auth_gate.dart';
import '../../ui/date_of_birth_field.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../auth/login_screen.dart' show newPasswordValidator;
import '../bus/bus_account_screens.dart';
import '../home/home_shell.dart' show MyTripsScreen;
import '../payment/payment_screens.dart';
import '../settings/app_update_ui.dart';
import '../settings/server_settings_screen.dart';
import '../support/sos_screen.dart';
import '../support/support_home_screen.dart';
import '../local/place_search.dart' show SavedPlacesScreen;

class ProfileScreen extends StatelessWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final u = s.user;
    final cs = Theme.of(context).colorScheme;
    // Customer booking off: only what the person already has (trips, payments) stays.
    final booking = s.config.customerBooking;
    void open(Widget w) => Navigator.push(context, MaterialPageRoute(builder: (_) => w));
    Future<void> openSignedIn(Widget w, String reason) async {
      if (await requireLogin(context, reasonKey: reason) && context.mounted) open(w);
    }

    return Scaffold(
      appBar: AppBar(title: Text(context.tr('nav_profile'))),
      body: ListView(padding: const EdgeInsets.fromLTRB(RbSpace.md, RbSpace.sm, RbSpace.md, RbSpace.md), children: [
        _ProfileHeader(onEdit: u == null ? null : () => open(const EditProfileScreen())),
        if (u != null) ...[
          const SizedBox(height: RbSpace.md),
          if (u.isDriver || s.driverMode)
            _Group(children: [
              SwitchListTile(
                secondary: Icon(Icons.local_taxi_outlined, color: cs.primary),
                title: Text(context.tr('driver_mode')),
                subtitle: Text(context.tr(s.driverMode ? 'driver_mode_on' : 'driver_mode_off')),
                value: s.driverMode,
                onChanged: (v) => s.setDriverMode(v),
              ),
            ])
          else
            _Group(children: [
              ListTile(
                leading: Icon(Icons.local_taxi_outlined, color: cs.primary),
                title: Text(context.tr('drive_with_us')),
                subtitle: Text(context.tr('drive_with_us_body')),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: () => s.setDriverMode(true),
              ),
            ]),
          if (staffPortalUrl(u.roles, s.config, s.prefs.serverUrl) != null)
            StaffPortalCard(url: staffPortalUrl(u.roles, s.config, s.prefs.serverUrl)!),
          SectionTitle(context.tr('account')),
          _Group(children: [
            _Tile(Icons.badge_outlined, context.tr('personal_info'), () => open(const EditProfileScreen())),
            if (!booking)
              _Tile(Icons.confirmation_number_outlined, context.tr('nav_trips'), () => open(const MyTripsScreen())),
            if (booking) _Tile(Icons.people_outline, context.tr('saved_passengers'), () => open(const SavedPassengersScreen())),
            if (booking) _Tile(Icons.bookmark_border_rounded, context.tr('saved_places'), () => open(const SavedPlacesScreen())),
            _Tile(Icons.receipt_long_outlined, context.tr('payment_history'), () => open(const PaymentHistoryScreen())),
            if (booking) _Tile(Icons.stars_outlined, context.tr('reward_points'), () => open(const LoyaltyScreen())),
            _Tile(Icons.devices_outlined, context.tr('devices'), () => open(const SessionsScreen())),
            _Tile(Icons.password_rounded, context.tr('change_password'), () => open(const ChangePasswordScreen())),
          ]),
        ],
        SectionTitle(context.tr('settings')),
        _Group(children: [
          ListTile(
            leading: const Icon(Icons.translate_rounded),
            title: Text(context.tr('language')),
            subtitle: Text(AppStrings.nativeNames[s.locale.languageCode] ?? s.locale.languageCode),
            trailing: const Icon(Icons.chevron_right_rounded),
            onTap: () => _pickLanguage(context),
          ),
          ListTile(
            leading: const Icon(Icons.dark_mode_outlined),
            title: Text(context.tr('theme')),
            subtitle: Text(context.tr('theme_${s.prefs.themeMode}')),
            trailing: const Icon(Icons.chevron_right_rounded),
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
                        border: Border.all(width: 3, color: a == s.accent ? cs.onSurface : Colors.transparent),
                      ),
                      child: a == s.accent ? const Icon(Icons.check_rounded, color: Colors.white, size: 18) : null,
                    ),
                  ),
                ),
            ]),
          ),
          SwitchListTile(
            key: const Key('faith_quotes'),
            secondary: const Icon(Icons.format_quote_rounded),
            title: Text(context.tr('faith_quotes')),
            subtitle: Text(context.tr('faith_quotes_help')),
            value: s.prefs.faithQuotes,
            onChanged: (v) async {
              await s.prefs.setFaithQuotes(v);
              s.refresh();
            },
          ),
          ListTile(
            leading: const Icon(Icons.dns_outlined),
            title: Text(context.tr('server_address')),
            subtitle: Text(s.prefs.serverUrl),
            trailing: const Icon(Icons.chevron_right_rounded),
            onTap: () => open(const ServerSettingsScreen()),
          ),
          const AppVersionTile(),
        ]),
        SectionTitle(context.tr('help_section')),
        _Group(children: [
          _Tile(Icons.shield_outlined, context.tr('safety_title'), () => openSignedIn(const SosScreen(), 'signin_reason_safety')),
          _Tile(Icons.support_agent_rounded, context.tr('support'), () => openSignedIn(const SupportHomeScreen(), 'signin_reason_support')),
          _Tile(Icons.info_outline_rounded, context.tr('about'), () => showAbout(context)),
        ]),
        const SizedBox(height: RbSpace.md),
        if (u != null)
          _Group(children: [
            ListTile(
              key: const Key('logout'),
              leading: const Icon(Icons.logout_rounded),
              title: Text(context.tr('logout')),
              onTap: () async {
                if (await confirm(context, context.tr('logout'), context.tr('logout_confirm'))) await s.logout();
              },
            ),
            ListTile(
              leading: Icon(Icons.delete_forever_outlined, color: cs.error),
              title: Text(context.tr('delete_account'), style: TextStyle(color: cs.error)),
              onTap: () => _deleteAccount(context),
            ),
          ])
        else
          _Group(children: [
            ListTile(
              leading: const Icon(Icons.exit_to_app_rounded),
              title: Text(context.tr('leave_guest')),
              onTap: () => s.leaveGuest(),
            ),
          ]),
        // Developer credit lives in About only (not on everyday screens).
        const SizedBox(height: 80),
      ]),
    );
  }

  static void showAbout(BuildContext context) {
    // Text and on/off come from Admin (Website content > Footer).
    final credit = context.read<AppState>().config.developerCredit;
    showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        icon: const Center(child: BrandMark(size: 48)), // Center: a dialog stretches its icon to the full width
        title: const Text('RideBooking'),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          Text(ctx.tr('about_text')),
          const SizedBox(height: 12),
          Text('${ctx.tr('version')} $appVersion'),
          if (credit.isNotEmpty) ...[
            const SizedBox(height: 12),
            Text(credit, textAlign: TextAlign.center, style: const TextStyle(fontWeight: FontWeight.w700)),
          ],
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

/// Avatar, name and phone, or the guest invitation to sign in.
class _ProfileHeader extends StatelessWidget {
  const _ProfileHeader({this.onEdit});
  final VoidCallback? onEdit;
  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final u = s.user;
    final accent = s.accent.color;
    return Container(
      padding: const EdgeInsets.all(RbSpace.md + 2),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(24),
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [RbColors.ink, Color.lerp(RbColors.ink, accent, 0.5)!],
        ),
      ),
      child: u == null
          ? Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                const CircleAvatar(radius: 26, backgroundColor: Colors.white24, child: Icon(Icons.explore_outlined, color: Colors.white)),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(context.tr('guest_profile_title'),
                        style: const TextStyle(color: Colors.white, fontSize: 18, fontWeight: FontWeight.w800)),
                    Text(context.tr('guest_profile_body'), style: const TextStyle(color: Color(0xFFD5DEEA))),
                  ]),
                ),
              ]),
              const SizedBox(height: RbSpace.md),
              FilledButton(
                style: FilledButton.styleFrom(backgroundColor: Colors.white, foregroundColor: RbColors.ink, minimumSize: const Size(0, 46)),
                onPressed: () => requireLogin(context),
                child: Text(context.tr('sign_in_or_create')),
              ),
            ])
          : InkWell(
              onTap: onEdit,
              child: Row(children: [
                CircleAvatar(
                  radius: 28,
                  backgroundColor: accent,
                  child: Text(u.fullName.isEmpty ? '?' : u.fullName[0].toUpperCase(),
                      style: const TextStyle(color: Colors.white, fontSize: 22, fontWeight: FontWeight.w800)),
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(u.fullName, style: const TextStyle(color: Colors.white, fontSize: 18, fontWeight: FontWeight.w800)),
                    Text('+91 ${u.phone}', style: const TextStyle(color: Color(0xFFD5DEEA))),
                    if (u.referralCode != null)
                      Text(context.tr('referral_code', {'code': u.referralCode}),
                          style: const TextStyle(color: Color(0xFFB9C6D8), fontSize: 12)),
                  ]),
                ),
                const Icon(Icons.edit_outlined, color: Colors.white),
              ]),
            ),
    );
  }
}

/// A rounded group of list tiles.
class _Group extends StatelessWidget {
  const _Group({required this.children});
  final List<Widget> children;
  @override
  Widget build(BuildContext context) => Card(
        clipBehavior: Clip.antiAlias,
        child: Column(children: [
          for (var i = 0; i < children.length; i++) ...[
            if (i > 0) const Divider(height: 1, indent: 56),
            children[i],
          ],
        ]),
      );
}

class _Tile extends StatelessWidget {
  const _Tile(this.icon, this.title, this.onTap);
  final IconData icon;
  final String title;
  final VoidCallback onTap;
  @override
  Widget build(BuildContext context) => ListTile(
        leading: Icon(icon),
        title: Text(title),
        trailing: const Icon(Icons.chevron_right_rounded),
        onTap: onTap,
      );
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
  late DateTime? _dob = DateTime.tryParse(u.dateOfBirth ?? '');
  bool _busy = false;

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    final s = context.read<AppState>();
    final dob = _dob == null ? null : Fmt.apiDate(_dob!);
    final newDob = dob == u.dateOfBirth ? null : dob;
    if (newDob != null && s.config.dateOfBirth.locked) {
      if (!await confirm(context, Fmt.date(_dob), context.tr('dob_confirm')) || !mounted) return;
    }
    setState(() => _busy = true);
    try {
      await s.api.put('/api/me',
          {'fullName': _name.text.trim(), 'email': _email.text.trim(), 'gender': ?_gender, 'dateOfBirth': ?newDob});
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
          const SizedBox(height: RbSpace.md),
          DateOfBirthField(
            key: const Key('profile_dob'),
            value: _dob,
            locked: u.dateOfBirth != null && context.watch<AppState>().config.dateOfBirth.locked,
            onChanged: (d) => setState(() => _dob = d),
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
              validator: (v) => newPasswordValidator(context, v),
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

/// Web portal for admin and operator accounts (they also use the app as customers). Null for customers and drivers.
/// Super Admin, City Admin and Support Admin share the one Admin Portal; the role decides what they see there.
String? staffPortalPath(Set<String> roles) {
  if (roles.contains('SUPER_ADMIN') || roles.contains('CITY_ADMIN') || roles.contains('SUPPORT_ADMIN')) return ':5173';
  if (roles.contains('OPERATOR')) return ':5174';
  return null;
}

/// Full address of the staff member's web portal. Hosted servers send the portal addresses in app-config; a local
/// http server falls back to the portal on the same computer. Null when there is no portal or no known address
/// (never a guessed address on a hosted server).
String? staffPortalUrl(Set<String> roles, AppConfig config, String serverUrl) {
  final path = staffPortalPath(roles);
  if (path == null) return null;
  final isOperator = path != ':5173';
  final hosted = isOperator ? config.operatorPortalUrl : config.adminPortalUrl;
  if (hosted != null && hosted.startsWith('https://')) return hosted;
  final server = Uri.tryParse(serverUrl);
  if (server == null || server.scheme != 'http' || server.host.isEmpty) return null;
  return 'http://${server.host}$path';
}

/// Tells staff where their own dashboard is.
class StaffPortalCard extends StatelessWidget {
  const StaffPortalCard({super.key, required this.url});
  final String url;
  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return Padding(
      padding: const EdgeInsets.only(top: RbSpace.md),
      child: _Group(children: [
        ListTile(
          key: const Key('staff_portal'),
          leading: Icon(Icons.admin_panel_settings_outlined, color: cs.primary),
          title: Text(context.tr('staff_portal_title')),
          subtitle: SelectableText(context.tr('staff_portal_body', {'url': url})),
        ),
      ]),
    );
  }
}
