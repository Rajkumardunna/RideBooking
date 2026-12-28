import 'package:material_ui/material_ui.dart';

import '../core/api_client.dart';
import '../core/l10n.dart';
import 'theme.dart';

/// Wraps every screen. The environment name (DEV, TESTING) is never shown to users: customers and staff
/// always see plain "RideBooking". The environment stays available to code in AppState.config.environment.
class TestingBanner extends StatelessWidget {
  const TestingBanner({super.key, required this.child});
  final Widget child;

  @override
  Widget build(BuildContext context) => child;
}

/// Translates a backend error to friendly text. Known codes have their own text (error_<CODE>).
String errorText(BuildContext context, Object e) {
  if (e is ApiException) {
    if (e.isTimeout) return context.tr('error_timeout');
    if (e.isNetwork) return context.tr('error_network');
    final key = 'error_${e.code}';
    final s = AppStrings.of(context);
    return s.has(key) ? s.t(key) : e.message;
  }
  return context.tr('error_generic');
}

void showError(BuildContext context, Object e) {
  ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(errorText(context, e))));
}

void showInfo(BuildContext context, String text) {
  ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
}

/// Loads data and shows loading / error (with retry) / empty / content.
class AsyncView<T> extends StatefulWidget {
  const AsyncView(
      {super.key, required this.load, required this.builder, this.isEmpty, this.emptyText, this.emptyIcon, this.embedded = false});
  final Future<T> Function() load;

  /// True when placed inside another scrolling list (no own scroll view, small loader).
  final bool embedded;
  final Widget Function(BuildContext, T, Future<void> Function() reload) builder;
  final bool Function(T)? isEmpty;
  final String? emptyText;
  final IconData? emptyIcon;

  @override
  State<AsyncView<T>> createState() => _AsyncViewState<T>();
}

class _AsyncViewState<T> extends State<AsyncView<T>> {
  late Future<T> _future = widget.load();

  Future<void> _reload() async {
    final f = widget.load();
    // Block body: an arrow here would return the Future to setState, which Flutter rejects (Retry did nothing).
    setState(() {
      _future = f;
    });
    await f.catchError((_) => null as dynamic);
  }

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<T>(
      future: _future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return widget.embedded
              ? const Padding(padding: EdgeInsets.all(24), child: LoadingView())
              : const LoadingView();
        }
        if (snap.hasError) return ErrorView(message: errorText(context, snap.error!), onRetry: _reload);
        final data = snap.data as T;
        if ((widget.isEmpty?.call(data) ?? false) && widget.embedded) {
          return EmptyView(text: widget.emptyText ?? context.tr('empty_generic'), icon: widget.emptyIcon);
        }
        if (widget.isEmpty?.call(data) ?? false) {
          return RefreshIndicator(
            onRefresh: _reload,
            child: ListView(children: [
              const SizedBox(height: 80),
              EmptyView(text: widget.emptyText ?? context.tr('empty_generic'), icon: widget.emptyIcon),
            ]),
          );
        }
        return widget.builder(context, data, _reload);
      },
    );
  }
}

class LoadingView extends StatelessWidget {
  const LoadingView({super.key});
  @override
  Widget build(BuildContext context) => Center(
        child: Semantics(label: context.tr('loading'), child: const CircularProgressIndicator()),
      );
}

class ErrorView extends StatelessWidget {
  const ErrorView({super.key, required this.message, this.onRetry});
  final String message;
  final VoidCallback? onRetry;
  @override
  Widget build(BuildContext context) => Center(
        child: Padding(
          padding: const EdgeInsets.all(RbSpace.lg),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            Icon(Icons.cloud_off_rounded, size: 48, color: Theme.of(context).colorScheme.error),
            const SizedBox(height: RbSpace.md),
            Text(message, textAlign: TextAlign.center),
            if (onRetry != null) ...[
              const SizedBox(height: RbSpace.md),
              OutlinedButton.icon(onPressed: onRetry, icon: const Icon(Icons.refresh), label: Text(context.tr('retry'))),
            ],
          ]),
        ),
      );
}

class EmptyView extends StatelessWidget {
  const EmptyView({super.key, required this.text, this.icon});
  final String text;
  final IconData? icon;
  @override
  Widget build(BuildContext context) => Center(
        child: Padding(
          padding: const EdgeInsets.all(RbSpace.lg),
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            Icon(icon ?? Icons.inbox_outlined, size: 52, color: Theme.of(context).colorScheme.outline),
            const SizedBox(height: RbSpace.md),
            Text(text, textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodyLarge),
          ]),
        ),
      );
}

/// "Not available yet" state for features whose server part is missing.
class NotAvailableView extends StatelessWidget {
  const NotAvailableView({super.key, this.detail});
  final String? detail;
  @override
  Widget build(BuildContext context) =>
      EmptyView(text: '${context.tr('not_available_yet')}${detail == null ? '' : '\n$detail'}', icon: Icons.construction_rounded);
}

class SectionTitle extends StatelessWidget {
  const SectionTitle(this.text, {super.key, this.trailing});
  final String text;
  final Widget? trailing;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(0, RbSpace.lg, 0, RbSpace.sm),
        child: Row(children: [
          Expanded(child: Semantics(header: true, child: Text(text, style: Theme.of(context).textTheme.titleMedium))),
          ?trailing,
        ]),
      );
}

class InfoCard extends StatelessWidget {
  const InfoCard({super.key, required this.child, this.onTap, this.padding = const EdgeInsets.all(RbSpace.md)});
  final Widget child;
  final VoidCallback? onTap;
  final EdgeInsets padding;
  @override
  Widget build(BuildContext context) => Card(
        clipBehavior: Clip.antiAlias,
        child: InkWell(onTap: onTap, child: Padding(padding: padding, child: child)),
      );
}

/// "NO_DRIVER" as "No driver": a code without its own translation is never shown raw.
String friendlyCode(String code) {
  final s = code.replaceAll('_', ' ').toLowerCase().trim();
  return s.isEmpty ? s : s[0].toUpperCase() + s.substring(1);
}

/// Coloured pill for statuses (CONFIRMED, PENDING ...). Text is always shown, colour is extra.
class StatusChip extends StatelessWidget {
  const StatusChip(this.status, {super.key});
  final String status;
  @override
  Widget build(BuildContext context) {
    final s = status.toUpperCase();
    final c = s.contains('CANCEL') || s.contains('FAIL') || s.contains('REJECT') || s.contains('EXPIRED')
        ? RbColors.danger
        : s.contains('PENDING') || s.contains('WAIT') || s.contains('LOCK') || s.contains('PROCESS') || s.contains('OFFER')
            ? RbColors.warning
            : RbColors.success;
    final key = 'status_$s';
    final text = AppStrings.of(context).has(key) ? context.tr(key) : friendlyCode(s);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(color: c.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(99)),
      child: Text(text, style: TextStyle(color: c, fontWeight: FontWeight.w700, fontSize: 12)),
    );
  }
}

class KeyValueRow extends StatelessWidget {
  const KeyValueRow(this.label, this.value, {super.key, this.bold = false});
  final String label;
  final String value;
  final bool bold;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(children: [
          Expanded(child: Text(label, style: Theme.of(context).textTheme.bodyMedium)),
          Text(value, style: TextStyle(fontWeight: bold ? FontWeight.w800 : FontWeight.w600, fontSize: bold ? 17 : 14)),
        ]),
      );
}

/// Asks for a short text (reason, OTP, counter offer ...).
Future<String?> promptText(BuildContext context,
    {required String title, String? hint, TextInputType? keyboard, String? initial, bool requiredField = true}) {
  final c = TextEditingController(text: initial);
  return showDialog<String>(
    context: context,
    builder: (ctx) => AlertDialog(
      title: Text(title),
      content: TextField(controller: c, autofocus: true, keyboardType: keyboard, decoration: InputDecoration(hintText: hint)),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx), child: Text(ctx.tr('cancel'))),
        FilledButton(
          style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
          onPressed: () {
            if (requiredField && c.text.trim().isEmpty) return;
            Navigator.pop(ctx, c.text.trim());
          },
          child: Text(ctx.tr('ok')),
        ),
      ],
    ),
  );
}

Future<bool> confirm(BuildContext context, String title, String message) async {
  final r = await showDialog<bool>(
    context: context,
    builder: (ctx) => AlertDialog(
      title: Text(title),
      content: Text(message),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(ctx.tr('no'))),
        FilledButton(
            style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
            onPressed: () => Navigator.pop(ctx, true),
            child: Text(ctx.tr('yes'))),
      ],
    ),
  );
  return r ?? false;
}

/// Simple idempotency key for payment/booking calls (one per user action).
String newIdempotencyKey(String prefix) =>
    '$prefix-${DateTime.now().microsecondsSinceEpoch.toRadixString(36)}-${Object().hashCode.toRadixString(36)}';
