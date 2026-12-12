import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../core/app_state.dart';
import '../core/l10n.dart';
import '../features/auth/login_screen.dart';
import '../features/auth/register_screen.dart';
import 'theme.dart';

/// Guest mode gate for protected actions (booking, payment, personal lists, account).
/// Returns true when the user is signed in, asking a guest to sign in or create an account first.
/// The caller simply continues its action when this returns true, so the pending action is kept.
Future<bool> requireLogin(BuildContext context, {String? reasonKey}) async {
  final s = context.read<AppState>();
  if (s.loggedIn) return true;
  final choice = await showModalBottomSheet<String>(
    context: context,
    showDragHandle: true,
    isScrollControlled: true,
    builder: (ctx) => SignInSheet(reasonKey: reasonKey),
  );
  if (choice == null || !context.mounted) return false;
  final ok = await Navigator.of(context).push<bool>(MaterialPageRoute(
    fullscreenDialog: true,
    builder: (_) => choice == 'register' ? const RegisterScreen() : const LoginScreen(returnOnSuccess: true),
  ));
  return ok == true && s.loggedIn;
}

/// The friendly "please sign in" sheet shown to guests.
class SignInSheet extends StatelessWidget {
  const SignInSheet({super.key, this.reasonKey});
  final String? reasonKey;

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(RbSpace.lg, 0, RbSpace.lg, RbSpace.lg),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Center(
            child: Container(
              width: 64,
              height: 64,
              decoration: BoxDecoration(color: cs.primary.withValues(alpha: 0.12), shape: BoxShape.circle),
              child: Icon(Icons.lock_open_rounded, color: cs.primary, size: 30),
            ),
          ),
          const SizedBox(height: RbSpace.md),
          Text(context.tr('signin_needed_title'), textAlign: TextAlign.center, style: Theme.of(context).textTheme.titleLarge),
          const SizedBox(height: RbSpace.sm),
          Text(context.tr(reasonKey ?? 'signin_needed_body'),
              textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodyMedium),
          const SizedBox(height: RbSpace.lg),
          FilledButton(key: const Key('sheet_signin'), onPressed: () => Navigator.pop(context, 'login'), child: Text(context.tr('sign_in'))),
          const SizedBox(height: RbSpace.sm),
          OutlinedButton(onPressed: () => Navigator.pop(context, 'register'), child: Text(context.tr('create_account'))),
          TextButton(onPressed: () => Navigator.pop(context), child: Text(context.tr('keep_exploring'))),
        ]),
      ),
    );
  }
}

/// Full-page version for tabs that only make sense with an account (My Trips, Alerts).
class GuestPromptView extends StatelessWidget {
  const GuestPromptView({super.key, required this.icon, required this.titleKey, required this.bodyKey});
  final IconData icon;
  final String titleKey;
  final String bodyKey;

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return Center(
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(RbSpace.xl),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Container(
            width: 96,
            height: 96,
            decoration: BoxDecoration(
              gradient: LinearGradient(colors: [cs.primary.withValues(alpha: 0.18), cs.primary.withValues(alpha: 0.05)]),
              shape: BoxShape.circle,
            ),
            child: Icon(icon, size: 44, color: cs.primary),
          ),
          const SizedBox(height: RbSpace.lg),
          Text(context.tr(titleKey), textAlign: TextAlign.center, style: Theme.of(context).textTheme.titleLarge),
          const SizedBox(height: RbSpace.sm),
          Text(context.tr(bodyKey), textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodyMedium),
          const SizedBox(height: RbSpace.lg),
          FilledButton.icon(
            onPressed: () => requireLogin(context),
            icon: const Icon(Icons.login_rounded),
            label: Text(context.tr('sign_in_or_create')),
          ),
        ]),
      ),
    );
  }
}
