import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/api_client.dart';
import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';

/// Saved passengers (BookTheBus): list, add and delete. The booking form can pick them.
/// API: GET/POST /api/bus/saved-passengers, DELETE /api/bus/saved-passengers/{id}.
class SavedPassengersScreen extends StatefulWidget {
  const SavedPassengersScreen({super.key});

  @override
  State<SavedPassengersScreen> createState() => _SavedPassengersScreenState();
}

class _SavedPassengersScreenState extends State<SavedPassengersScreen> {
  int _version = 0;

  Future<void> _add() async {
    final added = await showDialog<bool>(context: context, builder: (_) => const _AddPassengerDialog());
    if (added == true) setState(() => _version++);
  }

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('saved_passengers'))),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: _add,
        icon: const Icon(Icons.person_add_alt_1),
        label: Text(context.tr('add_passenger')),
      ),
      body: AsyncView<List<Map<String, dynamic>>>(
        key: ValueKey(_version),
        load: () async => ApiClient.items(await api.get('/api/bus/saved-passengers')),
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_saved_passengers'),
        emptyIcon: Icons.people_outline,
        builder: (context, list, reload) => ListView.separated(
          padding: const EdgeInsets.all(RbSpace.md),
          itemCount: list.length,
          separatorBuilder: (_, _) => const SizedBox(height: 8),
          itemBuilder: (context, i) {
            final p = list[i];
            return InfoCard(
              child: Row(children: [
                const Icon(Icons.person_outline),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text('${p['name'] ?? ''}', style: const TextStyle(fontWeight: FontWeight.w700)),
                    Text('${p['gender'] ?? ''} · ${toInt(p['age'])}'),
                  ]),
                ),
                IconButton(
                  tooltip: context.tr('delete'),
                  icon: const Icon(Icons.delete_outline),
                  onPressed: () async {
                    try {
                      await api.delete('/api/bus/saved-passengers/${toInt(p['id'])}');
                      await reload();
                    } catch (e) {
                      if (context.mounted) {
                        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(errorText(context, e))));
                      }
                    }
                  },
                ),
              ]),
            );
          },
        ),
      ),
    );
  }
}

class _AddPassengerDialog extends StatefulWidget {
  const _AddPassengerDialog();

  @override
  State<_AddPassengerDialog> createState() => _AddPassengerDialogState();
}

class _AddPassengerDialogState extends State<_AddPassengerDialog> {
  final _form = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _age = TextEditingController();
  String _gender = 'MALE';
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    _age.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await context.read<AppState>().api.post('/api/bus/saved-passengers',
          {'name': _name.text.trim(), 'age': int.parse(_age.text.trim()), 'gender': _gender, 'assistance': 'NONE'});
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) {
        setState(() {
          _saving = false;
          _error = errorText(context, e);
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text(context.tr('add_passenger')),
      content: Form(
        key: _form,
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          TextFormField(
            controller: _name,
            decoration: InputDecoration(labelText: context.tr('name')),
            validator: (v) => (v == null || v.trim().length < 2) ? context.tr('enter_name') : null,
          ),
          TextFormField(
            controller: _age,
            keyboardType: TextInputType.number,
            decoration: InputDecoration(labelText: context.tr('age')),
            validator: (v) {
              final n = int.tryParse(v?.trim() ?? '');
              return (n == null || n < 1 || n > 120) ? context.tr('enter_age') : null;
            },
          ),
          const SizedBox(height: 8),
          DropdownButtonFormField<String>(
            initialValue: _gender,
            decoration: InputDecoration(labelText: context.tr('gender')),
            items: const ['MALE', 'FEMALE', 'OTHER'].map((g) => DropdownMenuItem(value: g, child: Text(g))).toList(),
            onChanged: (g) => setState(() => _gender = g ?? 'MALE'),
          ),
          if (_error != null) Padding(padding: const EdgeInsets.only(top: 8), child: Text(_error!, style: const TextStyle(color: Colors.red))),
        ]),
      ),
      actions: [
        TextButton(onPressed: _saving ? null : () => Navigator.pop(context, false), child: Text(context.tr('cancel'))),
        FilledButton(onPressed: _saving ? null : _save, child: Text(context.tr('save'))),
      ],
    );
  }
}

/// Reward points: balance and history (earned, redeemed, expired). API: GET /api/bus/loyalty.
class LoyaltyScreen extends StatelessWidget {
  const LoyaltyScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('reward_points'))),
      body: AsyncView<Map<String, dynamic>>(
        load: () async => Map<String, dynamic>.from(await api.get('/api/bus/loyalty') as Map),
        isEmpty: (_) => false,
        builder: (context, data, reload) {
          final history = ApiClient.items(data['history']);
          return RefreshIndicator(
            onRefresh: reload,
            child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
              InfoCard(
                child: Row(children: [
                  const Icon(Icons.stars_rounded, size: 36),
                  const SizedBox(width: 12),
                  Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(context.tr('points_balance'), style: Theme.of(context).textTheme.bodySmall),
                    Text('${toInt(data['balance'])}', style: Theme.of(context).textTheme.headlineMedium),
                  ]),
                ]),
              ),
              SectionTitle(context.tr('points_history')),
              if (history.isEmpty) EmptyView(text: context.tr('no_points_yet'), icon: Icons.history),
              for (final t in history)
                ListTile(
                  leading: Icon(toInt(t['points']) >= 0 ? Icons.add_circle_outline : Icons.remove_circle_outline),
                  title: Text('${t['txnType'] ?? ''}'),
                  subtitle: Text('${t['reference'] ?? ''} · ${Fmt.dateTime(toDate(t['createdAt']))}'),
                  trailing: Text('${toInt(t['points']) > 0 ? '+' : ''}${toInt(t['points'])}',
                      style: const TextStyle(fontWeight: FontWeight.w700)),
                ),
            ]),
          );
        },
      ),
    );
  }
}
