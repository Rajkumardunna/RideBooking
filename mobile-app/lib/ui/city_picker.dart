import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../core/app_state.dart';
import '../core/l10n.dart';
import '../core/models.dart';
import 'widgets.dart';

/// Opens a searchable list of active cities (/api/public/cities). Returns the chosen city.
Future<City?> pickCity(BuildContext context, {String? title}) => Navigator.push<City>(
      context,
      MaterialPageRoute(builder: (_) => _CityPicker(title: title ?? context.tr('choose_city'))),
    );

class _CityPicker extends StatefulWidget {
  const _CityPicker({required this.title});
  final String title;
  @override
  State<_CityPicker> createState() => _CityPickerState();
}

class _CityPickerState extends State<_CityPicker> {
  String _q = '';
  late Future<List<City>> _all = _load();

  Future<List<City>> _load() async {
    final j = await context.read<AppState>().api.get('/api/public/cities', auth: false);
    return (j as List).cast<Map<String, dynamic>>().map(City.fromJson).toList();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.title)),
        body: Column(children: [
          Padding(
            padding: const EdgeInsets.all(12),
            child: TextField(
              autofocus: true,
              decoration: InputDecoration(prefixIcon: const Icon(Icons.search), hintText: context.tr('search_city')),
              onChanged: (v) => setState(() => _q = v.trim().toLowerCase()),
            ),
          ),
          Expanded(
            child: FutureBuilder<List<City>>(
              future: _all,
              builder: (context, snap) {
                if (snap.hasError) {
                  return ErrorView(message: errorText(context, snap.error!), onRetry: () => setState(() {
                        _all = _load();
                      }));
                }
                if (!snap.hasData) return const LoadingView();
                final list = snap.data!.where((c) => _q.isEmpty || c.name.toLowerCase().contains(_q)).toList();
                if (list.isEmpty) return EmptyView(text: context.tr('no_cities'));
                return ListView.builder(
                  itemCount: list.length,
                  itemBuilder: (_, i) => ListTile(
                    leading: const Icon(Icons.location_city_rounded),
                    title: Text(list[i].name),
                    subtitle: Text(list[i].state),
                    onTap: () => Navigator.pop(context, list[i]),
                  ),
                );
              },
            ),
          ),
        ]),
      );
}

/// A tappable field that shows the chosen city.
class CityField extends StatelessWidget {
  const CityField({super.key, required this.label, required this.city, required this.onChanged, this.icon = Icons.place_outlined});
  final String label;
  final City? city;
  final ValueChanged<City> onChanged;
  final IconData icon;
  @override
  Widget build(BuildContext context) => InkWell(
        borderRadius: BorderRadius.circular(14),
        onTap: () async {
          final c = await pickCity(context, title: label);
          if (c != null) onChanged(c);
        },
        child: InputDecorator(
          decoration: InputDecoration(labelText: label, prefixIcon: Icon(icon)),
          child: Text(city?.name ?? context.tr('tap_to_choose')),
        ),
      );
}
