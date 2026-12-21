import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../core/app_state.dart';
import '../core/l10n.dart';
import '../core/models.dart';
import 'widgets.dart';

/// Bus From / To places: any city, town or village in India (GET /api/public/bus/places, searched as you type).
///
/// A RideBooking city comes back as a [City] with its id. A town or village that is not a RideBooking city yet comes back
/// with id 0 (see [isUnlistedPlace]); no bus can run there, so the results screen says "No buses found" for it.
/// Its mandal, district and state are kept in [City.state] for display.
Future<City?> pickBusPlace(BuildContext context, {String? title}) => Navigator.push<City>(
      context,
      MaterialPageRoute(builder: (_) => _BusPlacePicker(title: title ?? context.tr('choose_city'))),
    );

/// True for a town or village picked from the all-India list that has no RideBooking city (so no buses yet).
bool isUnlistedPlace(City c) => c.id == 0;

/// Same place on both sides (From and To)?
bool sameBusPlace(City a, City b) =>
    a.id != 0 || b.id != 0 ? a.id == b.id : a.name.toLowerCase() == b.name.toLowerCase() && a.state.toLowerCase() == b.state.toLowerCase();

/// One suggestion from the server, as a [City] (id 0 when it is not a RideBooking city).
City busPlaceFromJson(Map<String, dynamic> j) {
  final where = <String>[
    for (final k in ['subDistrict', 'district', 'state'])
      if (j[k] != null && '${j[k]}'.trim().isNotEmpty) '${j[k]}',
  ];
  return City(toInt(j['cityId']), '${j['name']}', where.toSet().join(', '), '', 0, 0);
}

class _BusPlacePicker extends StatefulWidget {
  const _BusPlacePicker({required this.title});
  final String title;
  @override
  State<_BusPlacePicker> createState() => _BusPlacePickerState();
}

class _BusPlacePickerState extends State<_BusPlacePicker> {
  String _q = '';
  Timer? _wait;
  int _seq = 0;
  bool _loading = false;
  Object? _error;
  List<Map<String, dynamic>> _items = const [];

  @override
  void dispose() {
    _wait?.cancel();
    super.dispose();
  }

  void _changed(String v) {
    _q = v.trim();
    _wait?.cancel();
    if (_q.length < 2) {
      setState(() {
        _items = const [];
        _loading = false;
        _error = null;
      });
      return;
    }
    setState(() => _loading = true);
    _wait = Timer(const Duration(milliseconds: 250), _search);
  }

  Future<void> _search() async {
    final n = ++_seq;
    final q = _q;
    try {
      final j = await context.read<AppState>().api.get('/api/public/bus/places', query: {'q': q, 'limit': 20}, auth: false);
      if (!mounted || n != _seq) return;
      setState(() {
        _items = (j as List).cast<Map<String, dynamic>>();
        _loading = false;
        _error = null;
      });
    } catch (e) {
      if (!mounted || n != _seq) return;
      setState(() {
        _loading = false;
        _error = e;
      });
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.title)),
        body: Column(children: [
          Padding(
            padding: const EdgeInsets.all(12),
            child: TextField(
              key: const Key('bus_place_query'),
              autofocus: true,
              decoration: InputDecoration(prefixIcon: const Icon(Icons.search), hintText: context.tr('search_place_hint')),
              onChanged: _changed,
            ),
          ),
          Expanded(child: _body(context)),
        ]),
      );

  Widget _body(BuildContext context) {
    if (_q.length < 2) return EmptyView(text: context.tr('type_two_letters'));
    if (_error != null) return ErrorView(message: errorText(context, _error!), onRetry: _search);
    if (_loading && _items.isEmpty) return const LoadingView();
    if (_items.isEmpty) return EmptyView(text: context.tr('bus_place_not_found'));
    return ListView.builder(
      itemCount: _items.length,
      itemBuilder: (_, i) {
        final j = _items[i];
        final c = busPlaceFromJson(j);
        final buses = j['busesRun'] == true;
        return ListTile(
          leading: Icon(isUnlistedPlace(c) ? Icons.place_outlined : Icons.location_city_rounded),
          title: Text(c.name),
          subtitle: c.state.isEmpty ? null : Text(c.state),
          trailing: buses ? Chip(label: Text(context.tr('buses_tag')), visualDensity: VisualDensity.compact) : null,
          onTap: () => Navigator.pop(context, c),
        );
      },
    );
  }
}

/// A tappable field that shows the chosen bus place (any city, town or village in India).
class BusPlaceField extends StatelessWidget {
  const BusPlaceField({super.key, required this.label, required this.place, required this.onChanged, this.icon = Icons.place_outlined});
  final String label;
  final City? place;
  final ValueChanged<City> onChanged;
  final IconData icon;
  @override
  Widget build(BuildContext context) => InkWell(
        borderRadius: BorderRadius.circular(14),
        onTap: () async {
          final c = await pickBusPlace(context, title: label);
          if (c != null) onChanged(c);
        },
        child: InputDecorator(
          decoration: InputDecoration(labelText: label, prefixIcon: Icon(icon)),
          child: Text(place == null ? context.tr('tap_to_choose') : (place!.state.isEmpty ? place!.name : '${place!.name}, ${place!.state}'),
              maxLines: 1, overflow: TextOverflow.ellipsis),
        ),
      );
}
