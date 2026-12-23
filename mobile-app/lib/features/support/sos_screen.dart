import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:geolocator/geolocator.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';

/// Why the last [currentPosition] call found no location, or null when it found one.
/// [accuracyOff]: the Location switch is on, but Google "Location Accuracy" (Wi-Fi / network location) is off. A
/// Wi-Fi tablet without GPS then has no way to find its place, although everything looks switched on.
enum LocationProblem { serviceOff, accuracyOff, denied, deniedForever, noFix }

LocationProblem? lastLocationProblem;

/// The words for [problem] (Admin > Languages > Translations can change them).
String locationProblemKey(LocationProblem? problem) => switch (problem) {
      LocationProblem.accuracyOff => 'location_accuracy_off',
      LocationProblem.denied || LocationProblem.deniedForever => 'location_not_allowed',
      LocationProblem.noFix => 'location_not_found',
      _ => 'location_off',
    };

/// The phone's own answer (MainActivity): is the Location switch on, and is network (Wi-Fi) location on.
/// The location plugin only says "off" for both cases, so on its own it blames a switch that is on.
const _locationChannel = MethodChannel('ridebokking/location');

Future<({bool on, bool network})> _locationState() async {
  try {
    final m = await _locationChannel.invokeMapMethod<String, bool>('state');
    if (m != null) return (on: m['on'] ?? false, network: m['network'] ?? false);
  } catch (_) {/* not Android, or an old build: ask the plugin */}
  final on = await Geolocator.isLocationServiceEnabled();
  return (on: on, network: on);
}

/// Gets the phone location, asking permission if needed. Returns null if not allowed or not found; then
/// [lastLocationProblem] says why. Indoors, or on a Wi-Fi tablet, an exact (GPS) fix may never come, so it falls back
/// to an approximate (Wi-Fi / mobile network) fix, then to the phone's last known location, then to Android's own
/// location service. With "Location Accuracy" off, Google's "turn on" box is shown (one tap fixes it).
/// [quiet]: never shows a permission question or that box (background and automatic retries).
Future<Position?> currentPosition({bool quiet = false}) async {
  lastLocationProblem = null;
  final bool network;
  try {
    var p = await Geolocator.checkPermission();
    if (p == LocationPermission.denied && !quiet) p = await Geolocator.requestPermission();
    if (p == LocationPermission.denied || p == LocationPermission.deniedForever) {
      lastLocationProblem = p == LocationPermission.deniedForever ? LocationProblem.deniedForever : LocationProblem.denied;
      return null;
    }
    final state = await _locationState();
    if (!state.on) {
      lastLocationProblem = LocationProblem.serviceOff;
      return null;
    }
    network = state.network;
  } catch (_) {
    lastLocationProblem = LocationProblem.noFix;
    return null;
  }
  final tries = [
    if (network) ...const [(LocationAccuracy.high, 10), (LocationAccuracy.low, 10)],
    // Shows Google's box: give the person time to read it and tap OK.
    if (!network && !quiet) (LocationAccuracy.high, 45),
  ];
  for (final (accuracy, seconds) in tries) {
    final p = await _tryPosition(LocationSettings(accuracy: accuracy), seconds);
    if (p != null) return p;
  }
  try {
    final last = await Geolocator.getLastKnownPosition();
    if (last != null) return last;
  } catch (_) {/* none */}
  if (defaultTargetPlatform == TargetPlatform.android) {
    final p = await _tryPosition(AndroidSettings(accuracy: LocationAccuracy.high, forceLocationManager: true), 8);
    if (p != null) return p;
  }
  var accuracyOff = !network;
  try {
    if (accuracyOff) accuracyOff = !(await _locationState()).network; // the person may have just turned it on
  } catch (_) {/* keep */}
  lastLocationProblem = accuracyOff ? LocationProblem.accuracyOff : LocationProblem.noFix;
  return null;
}

Future<Position?> _tryPosition(LocationSettings settings, int seconds) async {
  try {
    return await Geolocator.getCurrentPosition(locationSettings: settings).timeout(Duration(seconds: seconds));
  } catch (_) {
    return null; // try the next way
  }
}

/// Opens what fixes [problem]: the phone's Location switch, or this app's permission page.
Future<void> openLocationFix(LocationProblem? problem) async {
  try {
    if (problem == LocationProblem.serviceOff) await Geolocator.openLocationSettings();
    if (problem == LocationProblem.deniedForever) await Geolocator.openAppSettings();
  } catch (_) {/* nothing to open */}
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
