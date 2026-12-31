import 'package:image_picker/image_picker.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/city_picker.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../home/launch_home.dart' show LaunchOfferBox;

const driverDocTypes = ['IDENTITY', 'DRIVING_LICENCE'];
const vehicleDocTypes = ['VEHICLE_RC', 'INSURANCE', 'PERMIT', 'FITNESS'];
const vehicleTypes = ['BIKE', 'AUTO', 'CAB', 'CAR'];

/// First step: choose the city (POST /api/driver/start).
class DriverStartView extends StatefulWidget {
  const DriverStartView({super.key, required this.onDone});
  final VoidCallback onDone;
  @override
  State<DriverStartView> createState() => _DriverStartViewState();
}

class _DriverStartViewState extends State<DriverStartView> {
  City? _city;
  bool _busy = false;

  @override
  Widget build(BuildContext context) => ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        const Icon(Icons.local_taxi_rounded, size: 64),
        const SizedBox(height: RbSpace.md),
        Text(context.tr('become_driver'), textAlign: TextAlign.center, style: Theme.of(context).textTheme.headlineSmall),
        const SizedBox(height: 8),
        Text(context.tr('become_driver_help'), textAlign: TextAlign.center),
        LaunchOfferBox(card: context.watch<AppState>().config.launch.driver),
        const SizedBox(height: RbSpace.lg),
        CityField(label: context.tr('your_city'), city: _city, onChanged: (c) => setState(() => _city = c)),
        const SizedBox(height: RbSpace.lg),
        FilledButton(
          onPressed: _busy || _city == null
              ? null
              : () async {
                  setState(() => _busy = true);
                  try {
                    await context.read<AppState>().api.post('/api/driver/start', {'cityId': _city!.id});
                    widget.onDone();
                  } catch (e) {
                    if (context.mounted) showError(context, e);
                  } finally {
                    if (mounted) setState(() => _busy = false);
                  }
                },
          child: Text(context.tr('start_registration')),
        ),
      ]);
}

/// Onboarding checklist: vehicles, documents, missing items, submit for review.
class DriverOnboardingView extends StatelessWidget {
  const DriverOnboardingView({super.key, required this.view, required this.reload});
  final Map<String, dynamic> view;
  final Future<void> Function() reload;

  @override
  Widget build(BuildContext context) {
    final p = view['profile'] as Map<String, dynamic>;
    final reqs = docRequirements(view);
    final todo = reqs.where((r) => needsAction(r['state'])).toList();
    final waiting = reqs.where((r) => r['state'] == 'PENDING_REVIEW').toList();
    final approved = reqs.where((r) => r['state'] == 'APPROVED').length;
    // Older servers send only the list of missing types.
    final legacyMissing = reqs.isEmpty ? ((view['missing'] as List?) ?? const []).map((e) => '$e').toList() : const <String>[];
    final status = '${p['status']}';
    final noVehicle = ((view['vehicles'] as List?) ?? const []).isEmpty;
    return RefreshIndicator(
      onRefresh: reload,
      child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
        InfoCard(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [
              Expanded(child: Text(context.tr('driver_status'), style: Theme.of(context).textTheme.titleMedium)),
              StatusChip(status),
            ]),
            const SizedBox(height: 6),
            Text(context.tr('driver_status_help_$status')),
            if ((p['reviewNote'] ?? '').toString().isNotEmpty) ...[
              const SizedBox(height: 6),
              Text('${context.tr('admin_note')}: ${p['reviewNote']}', style: const TextStyle(fontWeight: FontWeight.w600)),
            ],
          ]),
        ),
        if (reqs.isNotEmpty) ...[
          const SizedBox(height: RbSpace.sm),
          DocProgress(done: approved, waiting: waiting.length, total: reqs.length),
        ],
        if (todo.isNotEmpty || noVehicle) ...[
          SectionTitle(context.tr('still_needed')),
          if (noVehicle)
            ListTile(
              key: const Key('todo_vehicle'),
              dense: true,
              leading: const Icon(Icons.directions_car_filled_outlined, color: RbColors.warning),
              title: Text(context.tr('vehicle')),
              subtitle: Text(context.tr('add_vehicle_needed')),
              trailing: TextButton(onPressed: () => openAddVehicle(context, reload), child: Text(context.tr('add_vehicle'))),
            ),
          for (final r in todo)
            ListTile(
              key: Key('todo_${r['ownerType']}_${r['ownerId']}_${r['docType']}'),
              dense: true,
              leading: Icon(docStateIcon('${r['state']}'), color: docStateColor('${r['state']}')),
              title: Text(docLabel(context, view, r)),
              subtitle: Text(docStateText(context, r)),
              trailing: TextButton(
                onPressed: () => openDocUpload(context, r, reload),
                child: Text(context.tr(r['state'] == 'NOT_UPLOADED' ? 'upload' : 'upload_again')),
              ),
            ),
        ],
        if (waiting.isNotEmpty) ...[
          SectionTitle(context.tr('waiting_for_review')),
          for (final r in waiting)
            ListTile(
              key: Key('waiting_${r['ownerType']}_${r['ownerId']}_${r['docType']}'),
              dense: true,
              leading: const Icon(Icons.hourglass_top_rounded, color: RbColors.info),
              title: Text(docLabel(context, view, r)),
              subtitle: Text(context.tr('doc_state_PENDING_REVIEW_help')),
            ),
        ],
        if (legacyMissing.isNotEmpty) ...[
          SectionTitle(context.tr('still_needed')),
          for (final m in legacyMissing)
            ListTile(dense: true, leading: const Icon(Icons.error_outline, color: RbColors.warning), title: Text(context.tr('doc_$m'))),
        ],
        DriverDocsAndVehicles(view: view, reload: reload),
        const SizedBox(height: RbSpace.md),
        if (status == 'DRAFT' || status == 'MORE_INFO' || status == 'REJECTED')
          FilledButton(
            onPressed: () async {
              try {
                await context.read<AppState>().api.post('/api/driver/submit');
                await reload();
              } catch (e) {
                if (context.mounted) showError(context, e);
              }
            },
            child: Text(context.tr('submit_for_review')),
          ),
        const SizedBox(height: 80),
      ]),
    );
  }
}

/// Document requirements from GET /api/driver/me: one entry per document the driver or a vehicle needs,
/// with state NOT_UPLOADED, PENDING_REVIEW, APPROVED, REJECTED, RESUBMIT or EXPIRED.
List<Map<String, dynamic>> docRequirements(Map<String, dynamic> view) =>
    ((view['requirements'] as List?) ?? const []).cast<Map<String, dynamic>>();

/// States the driver has to act on (upload or upload again).
bool needsAction(Object? state) => const {'NOT_UPLOADED', 'REJECTED', 'RESUBMIT', 'EXPIRED'}.contains(state);

/// Maps a stored document status to the requirement state (for older servers).
String legacyDocState(String status) => switch (status) {
      'SUBMITTED' => 'PENDING_REVIEW',
      'MORE_INFO' => 'RESUBMIT',
      _ => status,
    };

IconData docStateIcon(String state) => switch (state) {
      'APPROVED' => Icons.verified_rounded,
      'PENDING_REVIEW' => Icons.hourglass_top_rounded,
      'REJECTED' => Icons.cancel_outlined,
      'RESUBMIT' => Icons.assignment_return_outlined,
      'EXPIRED' => Icons.event_busy_outlined,
      _ => Icons.upload_file_outlined,
    };

Color docStateColor(String state) => switch (state) {
      'APPROVED' => RbColors.success,
      'PENDING_REVIEW' => RbColors.info,
      'REJECTED' => RbColors.danger,
      _ => RbColors.warning,
    };

/// "Driving licence" or "Vehicle RC · TS09AB1234".
String docLabel(BuildContext context, Map<String, dynamic> view, Map<String, dynamic> r) {
  final name = context.tr('doc_${r['docType']}');
  if (r['ownerType'] != 'VEHICLE') return name;
  final v = ((view['vehicles'] as List?) ?? const []).cast<Map<String, dynamic>>().where((v) => toInt(v['id']) == toInt(r['ownerId'])).firstOrNull;
  return v == null ? name : '$name · ${v['registrationNumber']}';
}

String docStateText(BuildContext context, Map<String, dynamic> r) {
  final note = '${r['note'] ?? ''}';
  final base = context.tr('doc_state_${r['state']}');
  return note.isEmpty ? base : '$base · ${context.tr('reason')}: $note';
}

Future<void> openDocUpload(BuildContext context, Map<String, dynamic> r, Future<void> Function() reload) async {
  final vehicle = r['ownerType'] == 'VEHICLE';
  final ok = await Navigator.push<bool>(
      context,
      MaterialPageRoute(
          builder: (_) => UploadDocScreen(ownerType: '${r['ownerType']}', vehicleId: vehicle ? toInt(r['ownerId']) : null, docType: '${r['docType']}')));
  if (ok == true) await reload();
}

Future<void> openAddVehicle(BuildContext context, Future<void> Function() reload) async {
  final ok = await Navigator.push<bool>(context, MaterialPageRoute(builder: (_) => const AddVehicleScreen()));
  if (ok == true) await reload();
}

/// "2 of 5 approved · 3 waiting for review" bar.
class DocProgress extends StatelessWidget {
  const DocProgress({super.key, required this.done, required this.waiting, required this.total});
  final int done;
  final int waiting;
  final int total;
  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Text(context.tr('docs_progress', {'done': done, 'total': total, 'waiting': waiting}), style: Theme.of(context).textTheme.bodyMedium),
      const SizedBox(height: 6),
      ClipRRect(
        borderRadius: BorderRadius.circular(99),
        child: SizedBox(
          height: 8,
          child: Row(children: [
            if (done > 0) Expanded(flex: done, child: Container(color: RbColors.success)),
            if (waiting > 0) Expanded(flex: waiting, child: Container(color: RbColors.info)),
            if (total - done - waiting > 0) Expanded(flex: total - done - waiting, child: Container(color: cs.surfaceContainerHighest)),
          ]),
        ),
      ),
    ]);
  }
}

/// Shows vehicles and documents with upload buttons. Used in onboarding and in the approved driver's menu.
class DriverDocsAndVehicles extends StatelessWidget {
  const DriverDocsAndVehicles({super.key, required this.view, required this.reload});
  final Map<String, dynamic> view;
  final Future<void> Function() reload;

  List<Map<String, dynamic>> get _docs => ((view['documents'] as List?) ?? const []).cast<Map<String, dynamic>>();
  List<Map<String, dynamic>> get _vehicles => ((view['vehicles'] as List?) ?? const []).cast<Map<String, dynamic>>();

  Map<String, dynamic>? _latest(String ownerType, int ownerId, String type) {
    final l = _docs.where((d) => d['ownerType'] == ownerType && toInt(d['ownerId']) == ownerId && d['docType'] == type && d['status'] != 'REPLACED');
    return l.isEmpty ? null : l.first;
  }

  /// Documents this vehicle needs (from the server), or every vehicle document type for older servers.
  List<String> _vehicleTypesNeeded(int vehicleId) {
    final fromServer = docRequirements(view)
        .where((r) => r['ownerType'] == 'VEHICLE' && toInt(r['ownerId']) == vehicleId)
        .map((r) => '${r['docType']}')
        .toList();
    return fromServer.isEmpty ? vehicleDocTypes : fromServer;
  }

  @override
  Widget build(BuildContext context) {
    final me = toInt((view['profile'] as Map)['userId']);
    final activeId = toInt((view['profile'] as Map)['activeVehicleId']);
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      SectionTitle(context.tr('your_documents')),
      for (final t in driverDocTypes) _docTile(context, 'DRIVER', me, null, t),
      SectionTitle(context.tr('your_vehicles'),
          trailing: TextButton.icon(
            onPressed: () => openAddVehicle(context, reload),
            icon: const Icon(Icons.add),
            label: Text(context.tr('add_vehicle')),
          )),
      if (_vehicles.isEmpty) Text(context.tr('no_vehicles')),
      for (final v in _vehicles)
        Card(
          child: ExpansionTile(
            leading: Icon(v['vehicleType'] == 'BIKE' ? Icons.two_wheeler : Icons.directions_car_filled_outlined),
            title: Text('${v['registrationNumber']} · ${context.tr('vehicle_${v['vehicleType']}')}'),
            subtitle: Row(children: [
              StatusChip('${v['status']}'),
              if (toInt(v['id']) == activeId) ...[const SizedBox(width: 6), StatusChip(context.tr('active'))],
            ]),
            children: [
              for (final t in _vehicleTypesNeeded(toInt(v['id']))) _docTile(context, 'VEHICLE', toInt(v['id']), toInt(v['id']), t),
              if (v['status'] == 'APPROVED' && toInt(v['id']) != activeId)
                TextButton(
                  onPressed: () async {
                    try {
                      await context.read<AppState>().api.put('/api/driver/active-vehicle', {'vehicleId': v['id']});
                      await reload();
                    } catch (e) {
                      if (context.mounted) showError(context, e);
                    }
                  },
                  child: Text(context.tr('make_active')),
                ),
            ],
          ),
        ),
    ]);
  }

  Widget _docTile(BuildContext context, String ownerType, int ownerId, int? vehicleId, String type) {
    final d = _latest(ownerType, ownerId, type);
    final req = docRequirements(view)
        .where((r) => r['ownerType'] == ownerType && toInt(r['ownerId']) == ownerId && r['docType'] == type)
        .firstOrNull;
    final state = '${req?['state'] ?? (d == null ? 'NOT_UPLOADED' : legacyDocState('${d['status']}'))}';
    return ListTile(
      leading: Icon(docStateIcon(state), color: docStateColor(state)),
      title: Text(context.tr('doc_$type')),
      subtitle: Text([
        context.tr('doc_state_$state'),
        if (d?['expiresOn'] != null) '${context.tr('expires')} ${d!['expiresOn']}',
        if ((req?['note'] ?? d?['reviewNote'] ?? '').toString().isNotEmpty && state != 'APPROVED')
          '${context.tr('reason')}: ${req?['note'] ?? d?['reviewNote']}',
      ].join(' · ')),
      trailing: Row(mainAxisSize: MainAxisSize.min, children: [
        IconButton(
          tooltip: context.tr(state == 'NOT_UPLOADED' ? 'upload' : 'upload_again'),
          icon: const Icon(Icons.upload_file_rounded),
          onPressed: () async {
            final ok = await Navigator.push<bool>(
                context, MaterialPageRoute(builder: (_) => UploadDocScreen(ownerType: ownerType, vehicleId: vehicleId, docType: type)));
            if (ok == true) await reload();
          },
        ),
      ]),
    );
  }
}

class AddVehicleScreen extends StatefulWidget {
  const AddVehicleScreen({super.key});
  @override
  State<AddVehicleScreen> createState() => _AddVehicleScreenState();
}

class _AddVehicleScreenState extends State<AddVehicleScreen> {
  final _form = GlobalKey<FormState>();
  String _type = 'BIKE';
  final _reg = TextEditingController();
  final _make = TextEditingController();
  final _model = TextEditingController();
  final _color = TextEditingController();
  int _seats = 1;
  bool _busy = false;

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _busy = true);
    try {
      await context.read<AppState>().api.post('/api/driver/vehicles', {
        'vehicleType': _type,
        'registrationNumber': _reg.text.trim(),
        'make': _make.text.trim(),
        'model': _model.text.trim(),
        'color': _color.text.trim(),
        'seats': _seats,
      });
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.tr('add_vehicle'))),
        body: Form(
          key: _form,
          child: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
            DropdownButtonFormField<String>(
              initialValue: _type,
              decoration: InputDecoration(labelText: context.tr('vehicle_type')),
              items: vehicleTypes.map((t) => DropdownMenuItem(value: t, child: Text(context.tr('vehicle_$t')))).toList(),
              onChanged: (v) => setState(() {
                _type = v ?? 'BIKE';
                _seats = switch (_type) { 'BIKE' => 1, 'AUTO' => 3, _ => 4 };
              }),
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _reg,
              textCapitalization: TextCapitalization.characters,
              decoration: InputDecoration(labelText: context.tr('registration_number'), hintText: 'TS09AB1234'),
              validator: (v) => (v ?? '').trim().length < 6 ? context.tr('validation_required') : null,
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(controller: _make, decoration: InputDecoration(labelText: context.tr('make'))),
            const SizedBox(height: RbSpace.md),
            TextFormField(controller: _model, decoration: InputDecoration(labelText: context.tr('model'))),
            const SizedBox(height: RbSpace.md),
            TextFormField(controller: _color, decoration: InputDecoration(labelText: context.tr('colour'))),
            const SizedBox(height: RbSpace.md),
            Row(children: [
              Expanded(child: Text(context.tr('seats'))),
              IconButton(onPressed: _seats > 1 ? () => setState(() => _seats--) : null, icon: const Icon(Icons.remove)),
              Text('$_seats'),
              IconButton(onPressed: _seats < 8 ? () => setState(() => _seats++) : null, icon: const Icon(Icons.add)),
            ]),
            const SizedBox(height: RbSpace.lg),
            FilledButton(onPressed: _busy ? null : _save, child: Text(context.tr('save'))),
          ]),
        ),
      );
}

/// Uploads one document photo (JPG/PNG) with number and expiry date.
class UploadDocScreen extends StatefulWidget {
  const UploadDocScreen({super.key, required this.ownerType, required this.docType, this.vehicleId});
  final String ownerType;
  final String docType;
  final int? vehicleId;
  @override
  State<UploadDocScreen> createState() => _UploadDocScreenState();
}

class _UploadDocScreenState extends State<UploadDocScreen> {
  final _number = TextEditingController();
  DateTime? _expires;
  XFile? _file;
  bool _busy = false;

  bool get _needsExpiry => widget.docType != 'IDENTITY';

  Future<void> _pick(ImageSource src) async {
    try {
      final f = await ImagePicker().pickImage(source: src, maxWidth: 2000, imageQuality: 85);
      if (f != null) setState(() => _file = f);
    } catch (e) {
      if (mounted) showInfo(context, context.tr('picker_failed'));
    }
  }

  Future<void> _upload() async {
    if (_file == null) {
      showInfo(context, context.tr('choose_photo'));
      return;
    }
    if (_needsExpiry && _expires == null) {
      showInfo(context, context.tr('choose_expiry'));
      return;
    }
    setState(() => _busy = true);
    try {
      await context.read<AppState>().api.upload('/api/driver/documents',
          fields: {
            'ownerType': widget.ownerType,
            'docType': widget.docType,
            if (widget.vehicleId != null) 'vehicleId': '${widget.vehicleId}',
            if (_number.text.trim().isNotEmpty) 'docNumber': _number.text.trim(),
            if (_expires != null) 'expiresOn': Fmt.apiDate(_expires!),
          },
          fileField: 'file',
          bytes: await _file!.readAsBytes(),
          filename: _file!.name);
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.tr('doc_${widget.docType}'))),
        body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
          Text(context.tr('upload_help')),
          const SizedBox(height: RbSpace.md),
          TextField(controller: _number, decoration: InputDecoration(labelText: context.tr('document_number_optional'))),
          const SizedBox(height: RbSpace.md),
          if (_needsExpiry)
            InkWell(
              onTap: () async {
                final d = await showDatePicker(
                    context: context, firstDate: DateTime.now(), lastDate: DateTime.now().add(const Duration(days: 365 * 20)));
                if (d != null) setState(() => _expires = d);
              },
              child: InputDecorator(
                decoration: InputDecoration(labelText: context.tr('expiry_date'), prefixIcon: const Icon(Icons.event)),
                child: Text(_expires == null ? context.tr('tap_to_choose') : Fmt.date(_expires)),
              ),
            ),
          const SizedBox(height: RbSpace.md),
          Row(children: [
            Expanded(
                child: OutlinedButton.icon(
                    onPressed: () => _pick(ImageSource.camera), icon: const Icon(Icons.photo_camera), label: Text(context.tr('camera')))),
            const SizedBox(width: 12),
            Expanded(
                child: OutlinedButton.icon(
                    onPressed: () => _pick(ImageSource.gallery), icon: const Icon(Icons.photo_library), label: Text(context.tr('gallery')))),
          ]),
          if (_file != null) Padding(padding: const EdgeInsets.only(top: 8), child: Text('✓ ${_file!.name}')),
          const SizedBox(height: RbSpace.lg),
          FilledButton(onPressed: _busy ? null : _upload, child: Text(context.tr('upload'))),
        ]),
      );
}
