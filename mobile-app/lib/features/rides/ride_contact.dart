import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';

/// Opens the phone dialer with the other person's number (only sent by the server while the ride is live).
Future<void> callPhone(BuildContext context, String? phone) async {
  final p = (phone ?? '').replaceAll(RegExp(r'[^0-9+]'), '');
  if (p.isEmpty) {
    showInfo(context, context.tr('phone_not_available'));
    return;
  }
  var ok = false;
  try {
    ok = await launchUrl(Uri(scheme: 'tel', path: p), mode: LaunchMode.externalApplication);
  } catch (_) {}
  if (!ok && context.mounted) showInfo(context, context.tr('could_not_open'));
}

/// Opens turn-by-turn navigation (Google Maps app, or the browser) to a point.
Future<void> navigateTo(BuildContext context, double lat, double lng) async {
  final url = Uri.parse('https://www.google.com/maps/dir/?api=1&destination=$lat,$lng&travelmode=driving');
  var ok = false;
  try {
    ok = await launchUrl(url, mode: LaunchMode.externalApplication);
  } catch (_) {}
  if (!ok && context.mounted) showInfo(context, context.tr('could_not_open'));
}

/// Call + Chat buttons shown on a live ride (driver and customer side).
class RideContactBar extends StatelessWidget {
  const RideContactBar({super.key, required this.rideId, required this.phone, required this.name, required this.driverSide});
  final int rideId;
  final String? phone;
  final String name;
  final bool driverSide;

  @override
  Widget build(BuildContext context) {
    return Row(children: [
      Expanded(
        child: SizedBox(
          height: 48,
          child: OutlinedButton.icon(
            key: const Key('ride_call'),
            onPressed: () => callPhone(context, phone),
            icon: const Icon(Icons.call_rounded),
            label: Text(context.tr('call')),
          ),
        ),
      ),
      const SizedBox(width: 10),
      Expanded(
        child: SizedBox(
          height: 48,
          child: OutlinedButton.icon(
            key: const Key('ride_chat'),
            onPressed: () => Navigator.push(
                context, MaterialPageRoute(builder: (_) => RideChatScreen(rideId: rideId, name: name, driverSide: driverSide))),
            icon: const Icon(Icons.chat_bubble_outline_rounded),
            label: Text(context.tr('chat')),
          ),
        ),
      ),
    ]);
  }
}

/// In-ride chat. Polls the server every 3 seconds for new messages while open.
class RideChatScreen extends StatefulWidget {
  const RideChatScreen({super.key, required this.rideId, required this.name, required this.driverSide});
  final int rideId;
  final String name;
  final bool driverSide;
  @override
  State<RideChatScreen> createState() => _RideChatScreenState();
}

class _RideChatScreenState extends State<RideChatScreen> {
  final _items = <Map<String, dynamic>>[];
  final _text = TextEditingController();
  final _scroll = ScrollController();
  Timer? _timer;
  bool _canSend = true;
  bool _sending = false;
  // Messages shown as typed instead of translated (tapped "Show original").
  final Set<Object?> _showOriginal = {};

  String _shown(Map<String, dynamic> m) =>
      '${_showOriginal.contains(m['id']) && m['original'] != null ? m['original'] : m['text']}';
  bool _loaded = false;
  Object? _error;

  String get _path => widget.driverSide
      ? '/api/driver/localride/rides/${widget.rideId}/messages'
      : '/api/localride/rides/${widget.rideId}/messages';

  List<String> _quick(BuildContext context) => widget.driverSide
      ? [context.tr('chat_q_driver_coming'), context.tr('chat_q_driver_arrived'), context.tr('chat_q_driver_where')]
      : [context.tr('chat_q_customer_coming'), context.tr('chat_q_customer_here'), context.tr('chat_q_customer_wait')];

  @override
  void initState() {
    super.initState();
    _poll();
    _timer = Timer.periodic(const Duration(seconds: 3), (_) => _poll());
  }

  @override
  void dispose() {
    _timer?.cancel();
    _text.dispose();
    _scroll.dispose();
    super.dispose();
  }

  int get _lastId => _items.isEmpty ? 0 : toInt(_items.last['id']);

  Future<void> _poll() async {
    try {
      final r = await context.read<AppState>().api.get(_path, query: {'after': '$_lastId'}) as Map<String, dynamic>;
      if (!mounted) return;
      final fresh = ((r['items'] as List?) ?? const []).cast<Map<String, dynamic>>();
      setState(() {
        _add(fresh);
        _canSend = r['canSend'] == true;
        _loaded = true;
        _error = null;
      });
    } catch (e) {
      if (mounted) setState(() => _error = _loaded ? null : e);
    }
  }

  void _add(List<Map<String, dynamic>> fresh) {
    final known = _items.map((m) => toInt(m['id'])).toSet();
    final added = fresh.where((m) => !known.contains(toInt(m['id']))).toList();
    if (added.isEmpty) return;
    _items.addAll(added);
    _items.sort((a, b) => toInt(a['id']).compareTo(toInt(b['id'])));
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scroll.hasClients) _scroll.jumpTo(_scroll.position.maxScrollExtent);
    });
  }

  Future<void> _send(String text) async {
    final t = text.trim();
    if (t.isEmpty || _sending) return;
    setState(() => _sending = true);
    try {
      final m = await context.read<AppState>().api.post(_path, {'text': t}) as Map<String, dynamic>;
      if (!mounted) return;
      _text.clear();
      setState(() => _add([m]));
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return Scaffold(
      appBar: AppBar(title: Text(widget.name.isEmpty ? context.tr('chat') : widget.name)),
      body: Column(children: [
        Expanded(
          child: !_loaded
              ? (_error == null ? const LoadingView() : ErrorView(message: errorText(context, _error!), onRetry: _poll))
              : _items.isEmpty
                  ? EmptyView(text: context.tr('chat_empty'), icon: Icons.chat_bubble_outline_rounded)
                  : ListView.builder(
                      controller: _scroll,
                      padding: const EdgeInsets.all(RbSpace.md),
                      itemCount: _items.length,
                      itemBuilder: (context, i) {
                        final m = _items[i];
                        final mine = m['mine'] == true;
                        return Align(
                          alignment: mine ? AlignmentDirectional.centerEnd : AlignmentDirectional.centerStart,
                          child: Container(
                            constraints: BoxConstraints(maxWidth: MediaQuery.of(context).size.width * 0.75),
                            margin: const EdgeInsets.symmetric(vertical: 4),
                            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                            decoration: BoxDecoration(
                              color: mine ? cs.primary : cs.surfaceContainerHighest,
                              borderRadius: BorderRadius.circular(16),
                            ),
                            child: Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                              Text(_shown(m), style: TextStyle(color: mine ? cs.onPrimary : cs.onSurface, fontSize: 16)),
                              // Auto-translated into my app language: tap to see what was typed.
                              if (m['translated'] == true && m['original'] != null)
                                InkWell(
                                  key: Key('chat_orig_${m['id']}'),
                                  onTap: () => setState(() {
                                    final id = m['id'];
                                    if (!_showOriginal.remove(id)) _showOriginal.add(id);
                                  }),
                                  child: Padding(
                                    padding: const EdgeInsets.only(top: 4),
                                    child: Text(
                                      '${context.tr('chat_translated')} · ${context.tr(_showOriginal.contains(m['id']) ? 'chat_show_translation' : 'chat_show_original')}',
                                      style: TextStyle(fontSize: 11, decoration: TextDecoration.underline, color: cs.onSurface.withValues(alpha: 0.75)),
                                    ),
                                  ),
                                ),
                              const SizedBox(height: 2),
                              Text(Fmt.time(toDate(m['at'])),
                                  style: TextStyle(fontSize: 11, color: (mine ? cs.onPrimary : cs.onSurface).withValues(alpha: 0.7))),
                            ]),
                          ),
                        );
                      },
                    ),
        ),
        if (_loaded && !_canSend)
          Padding(padding: const EdgeInsets.all(RbSpace.md), child: Text(context.tr('chat_closed'), textAlign: TextAlign.center)),
        if (_loaded && _canSend)
          SafeArea(
            top: false,
            child: Column(children: [
              SizedBox(
                height: 44,
                child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.symmetric(horizontal: RbSpace.md), children: [
                  for (final q in _quick(context))
                    Padding(
                      padding: const EdgeInsetsDirectional.only(end: 8),
                      child: ActionChip(label: Text(q), onPressed: _sending ? null : () => _send(q)),
                    ),
                ]),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(RbSpace.md, 4, RbSpace.sm, RbSpace.sm),
                child: Row(children: [
                  Expanded(
                    child: TextField(
                      key: const Key('chat_input'),
                      controller: _text,
                      maxLength: 500,
                      minLines: 1,
                      maxLines: 4,
                      textInputAction: TextInputAction.send,
                      onSubmitted: _send,
                      decoration: InputDecoration(hintText: context.tr('chat_type_message'), counterText: ''),
                    ),
                  ),
                  IconButton(
                    key: const Key('chat_send'),
                    onPressed: _sending ? null : () => _send(_text.text),
                    icon: const Icon(Icons.send_rounded),
                    color: cs.primary,
                  ),
                ]),
              ),
            ]),
          ),
      ]),
    );
  }
}
