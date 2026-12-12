import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/l10n.dart';
import '../../core/prefs.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';

/// Testing build only: which backend server the app talks to.
class ServerSettingsScreen extends StatefulWidget {
  const ServerSettingsScreen({super.key});
  @override
  State<ServerSettingsScreen> createState() => _ServerSettingsScreenState();
}

class _ServerSettingsScreenState extends State<ServerSettingsScreen> {
  late final _c = TextEditingController(text: context.read<AppState>().prefs.serverUrl);
  String? _status;
  bool _busy = false;

  Future<void> _test() async {
    final s = context.read<AppState>();
    final url = _c.text.trim();
    if (!RegExp(r'^https?://[^\s/]+(:\d+)?$').hasMatch(url)) {
      setState(() => _status = context.tr('server_invalid'));
      return;
    }
    setState(() => _busy = true);
    await s.setServer(url);
    try {
      await s.api.get('/actuator/health', auth: false);
      setState(() => _status = context.tr('server_ok'));
    } catch (e) {
      if (mounted) setState(() => _status = errorText(context, e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('server_address'))),
      body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        Text(context.tr('server_help')),
        const SizedBox(height: RbSpace.md),
        TextField(
          controller: _c,
          keyboardType: TextInputType.url,
          decoration: InputDecoration(labelText: context.tr('server_address'), hintText: Prefs.defaultServer),
        ),
        const SizedBox(height: RbSpace.md),
        FilledButton(onPressed: _busy ? null : _test, child: Text(context.tr('save_and_test'))),
        if (_status != null) Padding(padding: const EdgeInsets.only(top: RbSpace.md), child: Text(_status!)),
      ]),
    );
  }
}
