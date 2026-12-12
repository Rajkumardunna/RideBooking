import 'package:geolocator/geolocator.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';

/// Gets the phone location, asking permission if needed. Returns null if not allowed.
Future<Position?> currentPosition() async {
  try {
    if (!await Geolocator.isLocationServiceEnabled()) return null;
    var p = await Geolocator.checkPermission();
    if (p == LocationPermission.denied) p = await Geolocator.requestPermission();
    if (p == LocationPermission.denied || p == LocationPermission.deniedForever) return null;
    return await Geolocator.getCurrentPosition(locationSettings: const LocationSettings(accuracy: LocationAccuracy.high))
        .timeout(const Duration(seconds: 15));
  } catch (_) {
    return null;
  }
}

class SosButton extends StatelessWidget {
  const SosButton({super.key, this.rideType, this.rideId});
  final String? rideType;
  final int? rideId;
  @override
  Widget build(BuildContext context) => FloatingActionButton.extended(
        heroTag: 'sos',
        backgroundColor: RbColors.danger,
        foregroundColor: Colors.white,
        tooltip: context.tr('sos_help'),
        onPressed: () =>
            Navigator.push(context, MaterialPageRoute(builder: (_) => SosScreen(rideType: rideType, rideId: rideId))),
        icon: const Icon(Icons.sos_rounded),
        label: const Text('SOS'),
      );
}

/// Safety centre: raise SOS, trusted contacts, emergency number.
/// The app never promises a guaranteed emergency response; it shows the national emergency number.
class SosScreen extends StatefulWidget {
  const SosScreen({super.key, this.rideType, this.rideId});
  final String? rideType;
  final int? rideId;
  @override
  State<SosScreen> createState() => _SosScreenState();
}

class _SosScreenState extends State<SosScreen> {
  bool _busy = false;
  Map<String, dynamic>? _result;
  int _v = 0;

  Future<void> _raise() async {
    if (!await confirm(context, context.tr('sos_confirm_title'), context.tr('sos_confirm_text'))) return;
    setState(() => _busy = true);
    try {
      final pos = await currentPosition();
      if (!mounted) return;
      if (pos == null) {
        showInfo(context, context.tr('location_needed'));
        return;
      }
      final r = await context.read<AppState>().api.post('/api/sos', {
        'rideType': ?widget.rideType,
        'rideId': ?widget.rideId,
        'latitude': pos.latitude,
        'longitude': pos.longitude,
      });
      setState(() => _result = r as Map<String, dynamic>);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _addContact() async {
    final name = await promptText(context, title: context.tr('contact_name'));
    if (name == null || !mounted) return;
    final phone = await promptText(context, title: context.tr('mobile_number'), keyboard: TextInputType.phone);
    if (phone == null || !mounted) return;
    if (!Fmt.validPhone(phone)) {
      showInfo(context, context.tr('validation_phone'));
      return;
    }
    try {
      await context.read<AppState>().api.post('/api/safety/trusted-contacts', {'name': name, 'phone': phone});
      setState(() => _v++);
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final incident = _result?['incident'] as Map<String, dynamic>?;
    final alerts = ((_result?['contactAlerts'] as List?) ?? const []).cast<Map<String, dynamic>>();
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('safety_title'))),
      body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        Container(
          padding: const EdgeInsets.all(RbSpace.md),
          decoration: BoxDecoration(color: RbColors.danger.withValues(alpha: 0.1), borderRadius: BorderRadius.circular(18)),
          child: Column(children: [
            Text(context.tr('emergency_call', {'number': _result?['emergencyNumber'] ?? s.config.emergencyNumber}),
                textAlign: TextAlign.center, style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: 8),
            Text(context.tr('sos_disclaimer'), textAlign: TextAlign.center),
          ]),
        ),
        const SizedBox(height: RbSpace.lg),
        SizedBox(
          height: 64,
          child: FilledButton.icon(
            style: FilledButton.styleFrom(backgroundColor: RbColors.danger),
            onPressed: _busy ? null : _raise,
            icon: const Icon(Icons.sos_rounded, size: 30),
            label: Text(context.tr('send_sos')),
          ),
        ),
        if (incident != null) ...[
          const SizedBox(height: RbSpace.md),
          InfoCard(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                Expanded(child: Text('${incident['incidentRef']}', style: const TextStyle(fontWeight: FontWeight.w700))),
                StatusChip('${incident['status']}'),
              ]),
              const SizedBox(height: 6),
              Text(context.tr('sos_sent_to', {'count': alerts.length})),
              for (final a in alerts) Text('• ${a['contactName']} (${a['status']}${a['provider'] == 'LOG_TEST' ? ', ${context.tr('test_only')}' : ''})'),
              TextButton(
                onPressed: () async {
                  await s.api.post('/api/sos/${incident['id']}/safe');
                  setState(() => _result = null);
                },
                child: Text(context.tr('i_am_safe')),
              ),
            ]),
          ),
        ],
        SectionTitle(context.tr('trusted_contacts'),
            trailing: TextButton.icon(onPressed: _addContact, icon: const Icon(Icons.add), label: Text(context.tr('add')))),
        AsyncView<List<Map<String, dynamic>>>(
          key: ValueKey(_v),
          embedded: true,
          load: () async => ((await s.api.get('/api/safety/trusted-contacts')) as List).cast<Map<String, dynamic>>(),
          isEmpty: (l) => l.isEmpty,
          emptyText: context.tr('no_trusted_contacts'),
          builder: (context, list, reload) => Column(children: [
            for (final c in list)
              Card(
                child: ListTile(
                  leading: const Icon(Icons.person_pin_outlined),
                  title: Text('${c['name']}'),
                  subtitle: Text(Fmt.maskPhone('${c['phone']}')),
                  trailing: IconButton(
                    tooltip: context.tr('remove'),
                    icon: const Icon(Icons.delete_outline),
                    onPressed: () async {
                      await s.api.delete('/api/safety/trusted-contacts/${toInt(c['id'])}');
                      setState(() => _v++);
                    },
                  ),
                ),
              ),
          ]),
        ),
      ]),
    );
  }
}
