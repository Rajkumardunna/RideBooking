import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/api_client.dart';
import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';

const ticketCategories = ['BOOKING', 'PAYMENT', 'CANCELLATION', 'REFUND', 'TICKET', 'SUBSCRIPTION', 'EARNINGS', 'DOCUMENTS', 'RIDE', 'OTHER'];

/// Help centre: chatbot + support tickets.
class SupportHomeScreen extends StatelessWidget {
  const SupportHomeScreen({super.key});
  @override
  Widget build(BuildContext context) => DefaultTabController(
        length: 2,
        child: Scaffold(
          appBar: AppBar(
            title: Text(context.tr('support')),
            bottom: TabBar(tabs: [Tab(text: context.tr('chat_assistant')), Tab(text: context.tr('my_tickets'))]),
          ),
          body: const TabBarView(children: [ChatbotView(), TicketsList()]),
        ),
      );
}

class _Msg {
  _Msg(this.text, this.mine, {this.offerTicket = false, this.category, this.topics = const []});
  final String text;
  final bool mine;
  final bool offerTicket;
  final String? category;
  final List<String> topics;
}

class ChatbotView extends StatefulWidget {
  const ChatbotView({super.key});
  @override
  State<ChatbotView> createState() => _ChatbotViewState();
}

class _ChatbotViewState extends State<ChatbotView> {
  final _c = TextEditingController();
  final _msgs = <_Msg>[];
  bool _busy = false;

  Future<void> _ask(String text) async {
    if (text.trim().isEmpty) return;
    final s = context.read<AppState>();
    setState(() {
      _msgs.add(_Msg(text.trim(), true));
      _busy = true;
    });
    _c.clear();
    try {
      final r = await s.api.post('/api/chatbot/ask', {
        'message': text.trim(),
        'role': s.driverMode ? 'DRIVER' : 'CUSTOMER',
        'language': s.locale.languageCode,
      }) as Map<String, dynamic>;
      setState(() => _msgs.add(_Msg('${r['answer'] ?? ''}', false,
          offerTicket: r['offerTicket'] == true,
          category: str(r['suggestedCategory']),
          topics: ((r['topics'] as List?) ?? const []).map((e) => '$e').toList())));
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Column(children: [
      Expanded(
        child: _msgs.isEmpty
            ? EmptyView(text: context.tr('chat_intro'), icon: Icons.smart_toy_outlined)
            : ListView.builder(
                padding: const EdgeInsets.all(RbSpace.md),
                itemCount: _msgs.length,
                itemBuilder: (context, i) {
                  final m = _msgs[i];
                  final scheme = Theme.of(context).colorScheme;
                  return Align(
                    alignment: m.mine ? Alignment.centerRight : Alignment.centerLeft,
                    child: Container(
                      constraints: BoxConstraints(maxWidth: MediaQuery.sizeOf(context).width * 0.8),
                      margin: const EdgeInsets.symmetric(vertical: 4),
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: m.mine ? scheme.primary : scheme.surfaceContainerHighest,
                        borderRadius: BorderRadius.circular(16),
                      ),
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Text(m.text, style: TextStyle(color: m.mine ? scheme.onPrimary : null)),
                        if (m.topics.isNotEmpty)
                          Wrap(spacing: 6, children: [
                            for (final t in m.topics) ActionChip(label: Text(t), onPressed: () => _ask(t)),
                          ]),
                        if (m.offerTicket)
                          TextButton.icon(
                            icon: const Icon(Icons.confirmation_number_outlined),
                            label: Text(context.tr('create_ticket')),
                            onPressed: () => Navigator.push(context,
                                MaterialPageRoute(builder: (_) => NewTicketScreen(category: m.category, description: _msgs.lastWhere((x) => x.mine).text))),
                          ),
                      ]),
                    ),
                  );
                },
              ),
      ),
      if (_busy) const LinearProgressIndicator(),
      SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(RbSpace.sm),
          child: Row(children: [
            Expanded(
              child: TextField(
                controller: _c,
                textInputAction: TextInputAction.send,
                onSubmitted: _ask,
                decoration: InputDecoration(hintText: context.tr('chat_hint')),
              ),
            ),
            const SizedBox(width: 8),
            IconButton.filled(tooltip: context.tr('send'), onPressed: () => _ask(_c.text), icon: const Icon(Icons.send_rounded)),
          ]),
        ),
      ),
    ]);
  }
}

class TicketsList extends StatelessWidget {
  const TicketsList({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const NewTicketScreen())),
        icon: const Icon(Icons.add),
        label: Text(context.tr('create_ticket')),
      ),
      body: AsyncView<List<Map<String, dynamic>>>(
        load: () async => ApiClient.items(await api.get('/api/support/tickets')),
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_tickets'),
        builder: (context, list, reload) => RefreshIndicator(
          onRefresh: reload,
          child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
            for (final t in list)
              Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: InfoCard(
                  onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => TicketDetailScreen(id: toInt(t['id'])))),
                  child: Row(children: [
                    Expanded(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Text('${t['subject']}', style: const TextStyle(fontWeight: FontWeight.w700)),
                        Text('${t['ticketRef']} · ${context.tr('cat_${t['category']}')} · ${Fmt.date(toDate(t['createdAt']))}',
                            style: Theme.of(context).textTheme.bodySmall),
                      ]),
                    ),
                    StatusChip('${t['status']}'),
                  ]),
                ),
              ),
          ]),
        ),
      ),
    );
  }
}

class NewTicketScreen extends StatefulWidget {
  const NewTicketScreen({super.key, this.category, this.description, this.relatedType, this.relatedId});
  final String? category;
  final String? description;
  final String? relatedType;
  final int? relatedId;
  @override
  State<NewTicketScreen> createState() => _NewTicketScreenState();
}

class _NewTicketScreenState extends State<NewTicketScreen> {
  final _form = GlobalKey<FormState>();
  late String _cat = ticketCategories.contains(widget.category) ? widget.category! : 'OTHER';
  final _subject = TextEditingController();
  late final _desc = TextEditingController(text: widget.description ?? '');
  bool _busy = false;

  Future<void> _submit() async {
    if (!_form.currentState!.validate()) return;
    final s = context.read<AppState>();
    setState(() => _busy = true);
    try {
      await s.api.post('/api/support/tickets', {
        'category': _cat,
        'subject': _subject.text.trim(),
        'description': _desc.text.trim(),
        'relatedType': ?widget.relatedType,
        'relatedId': ?widget.relatedId,
        'asRole': s.driverMode ? 'DRIVER' : 'CUSTOMER',
      });
      if (!mounted) return;
      showInfo(context, context.tr('ticket_created'));
      Navigator.pop(context);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.tr('create_ticket'))),
        body: Form(
          key: _form,
          child: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
            DropdownButtonFormField<String>(
              initialValue: _cat,
              decoration: InputDecoration(labelText: context.tr('category')),
              items: ticketCategories.map((c) => DropdownMenuItem(value: c, child: Text(context.tr('cat_$c')))).toList(),
              onChanged: (v) => setState(() => _cat = v ?? 'OTHER'),
            ),
            const SizedBox(height: RbSpace.md),
            TextFormField(
              controller: _subject,
              maxLength: 150,
              decoration: InputDecoration(labelText: context.tr('subject')),
              validator: (v) => (v ?? '').trim().isEmpty ? context.tr('validation_required') : null,
            ),
            TextFormField(
              controller: _desc,
              maxLines: 5,
              maxLength: 4000,
              decoration: InputDecoration(labelText: context.tr('description')),
              validator: (v) => (v ?? '').trim().isEmpty ? context.tr('validation_required') : null,
            ),
            const SizedBox(height: RbSpace.md),
            FilledButton(onPressed: _busy ? null : _submit, child: Text(context.tr('submit'))),
          ]),
        ),
      );
}

class TicketDetailScreen extends StatefulWidget {
  const TicketDetailScreen({super.key, required this.id});
  final int id;
  @override
  State<TicketDetailScreen> createState() => _TicketDetailScreenState();
}

class _TicketDetailScreenState extends State<TicketDetailScreen> {
  final _c = TextEditingController();
  int _v = 0;

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('ticket'))),
      body: AsyncView<Map<String, dynamic>>(
        key: ValueKey(_v),
        load: () async => await api.get('/api/support/tickets/${widget.id}') as Map<String, dynamic>,
        builder: (context, view, reload) {
          final t = view['ticket'] as Map<String, dynamic>;
          final msgs = ((view['messages'] as List?) ?? const []).cast<Map<String, dynamic>>();
          final open = t['status'] != 'CLOSED';
          return Column(children: [
            Expanded(
              child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
                Row(children: [
                  Expanded(child: Text('${t['subject']}', style: Theme.of(context).textTheme.titleMedium)),
                  StatusChip('${t['status']}'),
                ]),
                Text('${t['ticketRef']}', style: Theme.of(context).textTheme.bodySmall),
                const SizedBox(height: 8),
                Text('${t['description']}'),
                const Divider(height: 32),
                for (final m in msgs)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 8),
                    child: InfoCard(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Text(m['fromStaff'] == true ? context.tr('support_team') : context.tr('you'),
                            style: const TextStyle(fontWeight: FontWeight.w700)),
                        Text('${m['message']}'),
                        Text(Fmt.dateTime(toDate(m['createdAt'])), style: Theme.of(context).textTheme.bodySmall),
                      ]),
                    ),
                  ),
                if (open)
                  TextButton(
                    onPressed: () async {
                      await api.post('/api/support/tickets/${widget.id}/close');
                      setState(() => _v++);
                    },
                    child: Text(context.tr('close_ticket')),
                  ),
              ]),
            ),
            if (open)
              SafeArea(
                child: Padding(
                  padding: const EdgeInsets.all(RbSpace.sm),
                  child: Row(children: [
                    Expanded(child: TextField(controller: _c, decoration: InputDecoration(hintText: context.tr('write_reply')))),
                    const SizedBox(width: 8),
                    IconButton.filled(
                      tooltip: context.tr('send'),
                      icon: const Icon(Icons.send_rounded),
                      onPressed: () async {
                        if (_c.text.trim().isEmpty) return;
                        try {
                          await api.post('/api/support/tickets/${widget.id}/messages', {'message': _c.text.trim()});
                          _c.clear();
                          setState(() => _v++);
                        } catch (e) {
                          if (context.mounted) showError(context, e);
                        }
                      },
                    ),
                  ]),
                ),
              ),
          ]);
        },
      ),
    );
  }
}
