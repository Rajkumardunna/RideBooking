import 'dart:async';

import 'package:latlong2/latlong.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/auth_gate.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../support/sos_screen.dart' show currentPosition;

/// A chosen place: a readable name, the full address and its map point.
class PickedPlace {
  const PickedPlace({required this.name, required this.address, required this.point});
  final String name;
  final String address;
  final LatLng point;

  factory PickedPlace.fromJson(Map<String, dynamic> j) => PickedPlace(
        name: '${j['name'] ?? j['label'] ?? ''}',
        address: '${j['address'] ?? ''}',
        point: LatLng(toDouble(j['lat'] ?? j['latitude']), toDouble(j['lng'] ?? j['longitude'])),
      );

  Map<String, dynamic> toJson() => {'name': name, 'address': address, 'lat': point.latitude, 'lng': point.longitude};
}

/// Readable label for a map point from the backend (OpenStreetMap when online search is on, else nearest known place).
Future<PickedPlace> describePoint(BuildContext context, LatLng p) async {
  final s = context.read<AppState>();
  try {
    final j = await s.api.get(
        '/api/public/places/reverse?lat=${p.latitude}&lng=${p.longitude}&lang=${s.locale.languageCode}',
        auth: false) as Map<String, dynamic>;
    return PickedPlace(name: '${j['name']}', address: '${j['address']}', point: p);
  } catch (_) {
    final c = '${p.latitude.toStringAsFixed(5)}, ${p.longitude.toStringAsFixed(5)}';
    return PickedPlace(name: c, address: c, point: p);
  }
}

const _recentKey = 'recentPlaces';

/// Last places the person chose (kept on the phone, newest first, max 8).
List<PickedPlace> recentPlaces(AppState s) => s.prefs.getJsonList(_recentKey).map(PickedPlace.fromJson).toList();

Future<void> rememberPlace(AppState s, PickedPlace p) async {
  final list = recentPlaces(s).where((x) => x.name != p.name || (x.point.latitude - p.point.latitude).abs() > 0.0005).toList();
  list.insert(0, p);
  await s.prefs.setJsonList(_recentKey, list.take(8).map((e) => e.toJson()).toList());
}

/// Full-screen address search: type to search, or use current location, a saved place, a recent place,
/// or the map. Returns null when closed, or [PickedPlace]; a result with name '__map__' means "choose on map".
class PlaceSearchScreen extends StatefulWidget {
  const PlaceSearchScreen({super.key, required this.title, this.near, this.allowCurrentLocation = true});
  final String title;
  final LatLng? near;
  final bool allowCurrentLocation;

  static const chooseOnMap = '__map__';

  @override
  State<PlaceSearchScreen> createState() => _PlaceSearchScreenState();
}

class _PlaceSearchScreenState extends State<PlaceSearchScreen> {
  final _q = TextEditingController();
  final _focus = FocusNode();
  Timer? _debounce;
  List<PickedPlace> _results = const [];
  List<PickedPlace> _saved = const [];
  bool _searching = false;
  bool _locating = false;
  String? _error;
  int _seq = 0;

  @override
  void initState() {
    super.initState();
    _loadSaved();
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _q.dispose();
    _focus.dispose();
    super.dispose();
  }

  Future<void> _loadSaved() async {
    final s = context.read<AppState>();
    if (!s.loggedIn) return;
    try {
      final j = await s.api.get('/api/me/places') as List;
      if (mounted) setState(() => _saved = j.cast<Map<String, dynamic>>().map(PickedPlace.fromJson).toList());
    } catch (_) {/* saved places are optional here */}
  }

  void _onChanged(String v) {
    _debounce?.cancel();
    if (v.trim().length < 2) {
      setState(() {
        _results = const [];
        _searching = false;
        _error = null;
      });
      return;
    }
    _debounce = Timer(const Duration(milliseconds: 450), () => _search(v.trim()));
  }

  Future<void> _search(String q) async {
    final s = context.read<AppState>();
    final my = ++_seq;
    setState(() {
      _searching = true;
      _error = null;
    });
    try {
      final near = widget.near;
      final url = '/api/public/places/search?q=${Uri.encodeQueryComponent(q)}&lang=${s.locale.languageCode}'
          '${near == null ? '' : '&lat=${near.latitude}&lng=${near.longitude}'}';
      final j = await s.api.get(url, auth: false) as List;
      if (!mounted || my != _seq) return;
      setState(() => _results = j.cast<Map<String, dynamic>>().map(PickedPlace.fromJson).toList());
    } catch (e) {
      if (mounted && my == _seq) setState(() => _error = errorText(context, e));
    } finally {
      if (mounted && my == _seq) setState(() => _searching = false);
    }
  }

  Future<void> _useCurrent() async {
    setState(() => _locating = true);
    final p = await currentPosition();
    if (!mounted) return;
    if (p == null) {
      setState(() => _locating = false);
      showInfo(context, context.tr('location_unavailable'));
      return;
    }
    final place = await describePoint(context, LatLng(p.latitude, p.longitude));
    if (!mounted) return;
    setState(() => _locating = false);
    _pick(PickedPlace(name: context.tr('current_location'), address: place.address, point: place.point));
  }

  void _pick(PickedPlace p) {
    rememberPlace(context.read<AppState>(), p);
    Navigator.pop(context, p);
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final recents = recentPlaces(s);
    final typing = _q.text.trim().length >= 2;
    return Scaffold(
      appBar: AppBar(title: Text(widget.title)),
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(RbSpace.md, RbSpace.sm, RbSpace.md, RbSpace.sm),
          child: TextField(
            key: const Key('place_search_field'),
            controller: _q,
            focusNode: _focus,
            autofocus: true,
            keyboardType: TextInputType.streetAddress,
            textInputAction: TextInputAction.search,
            textCapitalization: TextCapitalization.words,
            onChanged: (v) {
              setState(() {});
              _onChanged(v);
            },
            onSubmitted: (v) {
              if (v.trim().length >= 2) _search(v.trim());
            },
            decoration: InputDecoration(
              hintText: context.tr('search_address_hint'),
              prefixIcon: const Icon(Icons.search_rounded),
              suffixIcon: _q.text.isEmpty
                  ? null
                  : IconButton(
                      tooltip: context.tr('clear'),
                      icon: const Icon(Icons.close_rounded),
                      onPressed: () {
                        _q.clear();
                        _onChanged('');
                        _focus.requestFocus();
                      },
                    ),
            ),
          ),
        ),
        if (_searching) const LinearProgressIndicator(minHeight: 2),
        Expanded(
          child: ListView(
            keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
            children: [
              if (!typing) ...[
                if (widget.allowCurrentLocation)
                  ListTile(
                    key: const Key('place_current'),
                    leading: _CircleIcon(icon: Icons.my_location_rounded, color: Theme.of(context).colorScheme.primary),
                    title: Text(context.tr('use_my_location')),
                    trailing: _locating ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2)) : null,
                    onTap: _locating ? null : _useCurrent,
                  ),
                ListTile(
                  key: const Key('place_on_map'),
                  leading: const _CircleIcon(icon: Icons.map_outlined, color: RbService.bus),
                  title: Text(context.tr('choose_on_map')),
                  onTap: () => Navigator.pop(context, PickedPlace(name: PlaceSearchScreen.chooseOnMap, address: '', point: const LatLng(0, 0))),
                ),
                if (_saved.isNotEmpty) ...[
                  SectionTitle(context.tr('saved_places')),
                  for (final p in _saved)
                    ListTile(
                      leading: _CircleIcon(icon: _savedIcon(p.name), color: RbColors.success),
                      title: Text(p.name),
                      subtitle: Text(p.address, maxLines: 1, overflow: TextOverflow.ellipsis),
                      onTap: () => _pick(p),
                    ),
                ],
                if (recents.isNotEmpty) ...[
                  SectionTitle(context.tr('recent_places')),
                  for (final p in recents)
                    ListTile(
                      leading: const _CircleIcon(icon: Icons.history_rounded, color: RbColors.inkSoft),
                      title: Text(p.name),
                      subtitle: Text(p.address, maxLines: 1, overflow: TextOverflow.ellipsis),
                      onTap: () => _pick(p),
                    ),
                ],
              ] else ...[
                if (_error != null)
                  Padding(padding: const EdgeInsets.all(RbSpace.md), child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error))),
                if (!_searching && _error == null && _results.isEmpty)
                  Padding(
                    padding: const EdgeInsets.all(RbSpace.lg),
                    child: Column(children: [
                      Text(context.tr('no_places_found'), textAlign: TextAlign.center),
                      const SizedBox(height: RbSpace.sm),
                      OutlinedButton.icon(
                        onPressed: () =>
                            Navigator.pop(context, PickedPlace(name: PlaceSearchScreen.chooseOnMap, address: '', point: const LatLng(0, 0))),
                        icon: const Icon(Icons.map_outlined),
                        label: Text(context.tr('choose_on_map')),
                      ),
                    ]),
                  ),
                for (final p in _results)
                  ListTile(
                    leading: const _CircleIcon(icon: Icons.place_outlined, color: RbColors.danger),
                    title: Text(p.name),
                    subtitle: Text(p.address, maxLines: 2, overflow: TextOverflow.ellipsis),
                    onTap: () => _pick(p),
                  ),
              ],
            ],
          ),
        ),
      ]),
    );
  }
}

IconData _savedIcon(String label) {
  final l = label.toLowerCase();
  if (l.contains('home') || l.contains('ఇల్లు') || l.contains('घर')) return Icons.home_rounded;
  if (l.contains('work') || l.contains('office') || l.contains('ఆఫీస్') || l.contains('ऑफ़िस')) return Icons.work_rounded;
  return Icons.bookmark_rounded;
}

class _CircleIcon extends StatelessWidget {
  const _CircleIcon({required this.icon, required this.color});
  final IconData icon;
  final Color color;
  @override
  Widget build(BuildContext context) => Container(
        width: 40,
        height: 40,
        decoration: BoxDecoration(color: color.withValues(alpha: 0.12), shape: BoxShape.circle),
        child: Icon(icon, color: color, size: 22),
      );
}

/// Profile → Saved places: add (by search), rename and remove Home, Work and other places.
class SavedPlacesScreen extends StatefulWidget {
  const SavedPlacesScreen({super.key});
  @override
  State<SavedPlacesScreen> createState() => _SavedPlacesScreenState();
}

class _SavedPlacesScreenState extends State<SavedPlacesScreen> {
  late Future<List<Map<String, dynamic>>> _load = _fetch();

  Future<List<Map<String, dynamic>>> _fetch() async =>
      ((await context.read<AppState>().api.get('/api/me/places')) as List).cast<Map<String, dynamic>>();

  void _reload() => setState(() {
        _load = _fetch();
      });

  Future<void> _add() async {
    final picked = await Navigator.push<PickedPlace>(
        context, MaterialPageRoute(builder: (_) => PlaceSearchScreen(title: context.tr('add_place'))));
    if (picked == null || picked.name == PlaceSearchScreen.chooseOnMap || !mounted) return;
    final label = await promptText(context, title: context.tr('place_label'), hint: context.tr('place_label_hint'));
    if (label == null || !mounted) return;
    try {
      await context.read<AppState>().api.post('/api/me/places',
          {'label': label, 'address': picked.address.isEmpty ? picked.name : picked.address, 'latitude': picked.point.latitude, 'longitude': picked.point.longitude});
      _reload();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _remove(Map<String, dynamic> p) async {
    if (!await confirm(context, context.tr('remove_place'), '${p['label']}')) return;
    if (!mounted) return;
    try {
      await context.read<AppState>().api.delete('/api/me/places/${p['id']}');
      _reload();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('saved_places'))),
      floatingActionButton: FloatingActionButton.extended(
        key: const Key('add_place'),
        onPressed: () async {
          if (await requireLogin(context)) _add();
        },
        icon: const Icon(Icons.add_location_alt_outlined),
        label: Text(context.tr('add_place')),
      ),
      body: FutureBuilder<List<Map<String, dynamic>>>(
        future: _load,
        builder: (context, snap) {
          if (snap.hasError) return ErrorView(message: errorText(context, snap.error!), onRetry: _reload);
          if (!snap.hasData) return const LoadingView();
          final list = snap.data!;
          if (list.isEmpty) return EmptyView(text: context.tr('no_saved_places'), icon: Icons.bookmark_add_outlined);
          return ListView(padding: const EdgeInsets.only(bottom: 96), children: [
            for (final p in list)
              ListTile(
                leading: _CircleIcon(icon: _savedIcon('${p['label']}'), color: RbColors.success),
                title: Text('${p['label']}'),
                subtitle: Text('${p['address']}', maxLines: 2, overflow: TextOverflow.ellipsis),
                trailing: IconButton(
                  tooltip: context.tr('remove_place'),
                  icon: const Icon(Icons.delete_outline_rounded),
                  onPressed: () => _remove(p),
                ),
              ),
          ]);
        },
      ),
    );
  }
}
