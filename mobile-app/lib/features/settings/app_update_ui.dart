import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/app_state.dart';
import '../../core/app_update.dart';
import '../../core/l10n.dart';
import '../../ui/widgets.dart';

/// Shows the update notice once per newer build (an update that is required is shown every start).
Future<void> maybeShowUpdateNotice(BuildContext context) async {
  final s = context.read<AppState>();
  final latest = s.config.latestRelease;
  final status = updateStatus(latest, s.config.minSupportedVersion);
  if (latest == null || status == UpdateStatus.upToDate) return;
  if (status == UpdateStatus.available && s.prefs.updateDismissedBuild >= latest.build) return;
  await showUpdateDialog(context, latest, required: status == UpdateStatus.required);
}

Future<void> showUpdateDialog(BuildContext context, ReleaseInfo r, {required bool required}) async {
  final s = context.read<AppState>();
  final uri = r.downloadUri;
  // A required update (force update) cannot be closed while there is a link to download it.
  final blocking = required && uri != null;
  await showDialog<void>(
    context: context,
    barrierDismissible: !required,
    builder: (ctx) => PopScope(
      canPop: !blocking,
      child: AlertDialog(
        key: const Key('update_dialog'),
        icon: Icon(required ? Icons.system_update_alt_rounded : Icons.new_releases_outlined, size: 36),
        title: Text(ctx.tr(required ? 'update_required_title' : 'update_title')),
        content: SingleChildScrollView(
          child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(ctx.tr('update_body', {'version': '${r.version} (${r.build})', 'current': '$appVersion ($appBuild)'})),
            if (required) ...[
              const SizedBox(height: 8),
              Text(ctx.tr('update_required_body'), style: const TextStyle(fontWeight: FontWeight.w600)),
            ],
            if (r.notes != null) ...[
              const SizedBox(height: 12),
              Text(ctx.tr('update_whats_new'), style: const TextStyle(fontWeight: FontWeight.w700)),
              const SizedBox(height: 4),
              Text(r.notes!),
            ],
            const SizedBox(height: 12),
            Text(ctx.tr(uri == null ? 'update_no_link' : 'update_how'), style: Theme.of(ctx).textTheme.bodySmall),
            if (r.sha256 != null) ...[
              const SizedBox(height: 8),
              SelectableText('SHA-256: ${r.sha256}', style: Theme.of(ctx).textTheme.bodySmall?.copyWith(fontFamily: 'monospace')),
            ],
          ]),
        ),
        actions: [
          if (!blocking)
            TextButton(
              key: const Key('update_later'),
              onPressed: () {
                if (!required) s.prefs.setUpdateDismissedBuild(r.build);
                Navigator.pop(ctx);
              },
              child: Text(ctx.tr('update_later')),
            ),
          if (uri != null)
            FilledButton(
              key: const Key('update_download'),
              onPressed: () async {
                // A required update keeps the notice open, so the old app cannot be used after coming back.
                if (!blocking) Navigator.pop(ctx);
                // Opens the browser, which downloads the file. Android then asks the user to install it.
                final ok = await launchUrl(uri, mode: LaunchMode.externalApplication);
                if (!ok && context.mounted) showInfo(context, context.tr('update_open_failed'));
              },
              child: Text(ctx.tr('update_download')),
            ),
        ],
      ),
    ),
  );
}

/// "App version" row in Profile: shows the version and checks for a newer one on tap.
class AppVersionTile extends StatefulWidget {
  const AppVersionTile({super.key});

  @override
  State<AppVersionTile> createState() => _AppVersionTileState();
}

class _AppVersionTileState extends State<AppVersionTile> {
  bool _checking = false;

  Future<void> _check() async {
    final s = context.read<AppState>();
    setState(() => _checking = true);
    await s.loadConfig();
    if (!mounted) return;
    setState(() => _checking = false);
    final latest = s.config.latestRelease;
    final status = updateStatus(latest, s.config.minSupportedVersion);
    if (latest == null || status == UpdateStatus.upToDate) {
      showInfo(context, context.tr('update_latest'));
    } else {
      await showUpdateDialog(context, latest, required: status == UpdateStatus.required);
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final latest = s.config.latestRelease;
    final status = updateStatus(latest, s.config.minSupportedVersion);
    return ListTile(
      key: const Key('app_version'),
      leading: const Icon(Icons.system_update_outlined),
      title: Text('${context.tr('version')} $appVersion ($appBuild)'),
      subtitle: Text(status == UpdateStatus.upToDate
          ? context.tr('update_check')
          : context.tr('update_ready', {'version': latest!.version})),
      trailing: _checking
          ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
          : const Icon(Icons.chevron_right_rounded),
      onTap: _checking ? null : _check,
    );
  }
}
