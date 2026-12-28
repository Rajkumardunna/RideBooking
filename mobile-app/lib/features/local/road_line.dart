import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/app_state.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';

/// Map layer: the way from [from] to [to] along the roads (solid line). Until the server answers, or when it
/// knows no road (Admin > Settings, MAPS), a dashed straight line is drawn. Fares never depend on this line.
class RoadLineLayer extends StatefulWidget {
  const RoadLineLayer({super.key, required this.from, required this.to, this.onRoad});
  final LatLng from;
  final LatLng to;

  /// Called once with the road points, so that the map can show the whole way.
  final ValueChanged<List<LatLng>>? onRoad;

  @override
  State<RoadLineLayer> createState() => _RoadLineLayerState();
}

class _RoadLineLayerState extends State<RoadLineLayer> {
  List<LatLng> _road = const [];

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant RoadLineLayer old) {
    super.didUpdateWidget(old);
    if (old.from != widget.from || old.to != widget.to) {
      _road = const [];
      _load();
    }
  }

  Future<void> _load() async {
    final from = widget.from, to = widget.to;
    if (from == to) return;
    try {
      final r = await context.read<AppState>().api.get('/api/public/places/route', auth: false, query: {
        'fromLat': '${from.latitude}',
        'fromLng': '${from.longitude}',
        'toLat': '${to.latitude}',
        'toLng': '${to.longitude}',
      });
      if (!mounted || from != widget.from || to != widget.to) return;
      final road = roadPoints(r);
      if (road.isEmpty) return;
      setState(() => _road = road);
      widget.onRoad?.call(road);
    } catch (_) {
      // No road line: the straight line stays.
    }
  }

  @override
  Widget build(BuildContext context) {
    final color = Theme.of(context).colorScheme.primary;
    return PolylineLayer(polylines: [
      if (_road.isEmpty)
        Polyline(points: [widget.from, widget.to], color: color, strokeWidth: 5, pattern: StrokePattern.dashed(segments: const [14, 8]))
      else
        Polyline(points: _road, color: color, strokeWidth: 5),
    ]);
  }
}

/// Points of the server's answer {"points": [[lat, lng], ...]}; empty when there is no usable line.
List<LatLng> roadPoints(Object? answer) {
  final raw = answer is Map ? answer['points'] : null;
  if (raw is! List || raw.length < 2) return const [];
  return [
    for (final p in raw)
      if (p is List && p.length == 2) LatLng(toDouble(p[0]), toDouble(p[1])),
  ];
}

/// OpenStreetMap credit and "Fix the map" link, as the free map and route servers ask.
class MapCredit extends StatelessWidget {
  const MapCredit({super.key});
  @override
  Widget build(BuildContext context) => Align(
        alignment: Alignment.bottomLeft,
        child: Padding(
          padding: const EdgeInsets.all(8),
          child: GestureDetector(
            onTap: () => launchUrl(Uri.parse('https://www.openstreetmap.org/fixthemap'), mode: LaunchMode.externalApplication),
            child: Text('© OpenStreetMap contributors · ${context.tr('fix_the_map')}',
                style: const TextStyle(fontSize: 10, color: Colors.black87, backgroundColor: Color(0xCCFFFFFF))),
          ),
        ),
      );
}
