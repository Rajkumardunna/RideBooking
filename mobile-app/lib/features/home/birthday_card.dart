import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/l10n.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../profile/profile_screen.dart' show EditProfileScreen;

/// Home card for signed-in customers while the birthday offer is on: happy birthday (the offer can be used now) or
/// "add your date of birth". The server decides which one; the words come from Admin > System Configuration (BIRTHDAY).
class BirthdayCard extends StatefulWidget {
  const BirthdayCard({super.key});
  @override
  State<BirthdayCard> createState() => _BirthdayCardState();
}

class _BirthdayCardState extends State<BirthdayCard> {
  Map<String, dynamic>? _offer;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final r = await context.read<AppState>().api.get('/api/bus/birthday-offer');
      if (mounted && r is Map<String, dynamic>) setState(() => _offer = r);
    } catch (_) {
      // An older server or no network: no card.
    }
  }

  @override
  Widget build(BuildContext context) {
    final title = _offer?['title'];
    if (title == null) return const SizedBox.shrink();
    final add = _offer!['state'] == 'ADD_DOB';
    final text = _offer!['text'];
    final t = Theme.of(context).textTheme;
    return Padding(
      key: const Key('birthday_card'),
      padding: const EdgeInsets.only(top: RbSpace.lg),
      child: InfoCard(
        child: Row(children: [
          Icon(add ? Icons.card_giftcard_rounded : Icons.cake_rounded, size: 34, color: Theme.of(context).colorScheme.primary),
          const SizedBox(width: 14),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('$title', style: t.titleMedium),
              if (text != null) Text('$text', style: t.bodySmall),
              if (add)
                TextButton(
                  key: const Key('birthday_add_dob'),
                  style: TextButton.styleFrom(padding: EdgeInsets.zero),
                  onPressed: () async {
                    await Navigator.push(context, MaterialPageRoute(builder: (_) => const EditProfileScreen()));
                    if (mounted) _load();
                  },
                  child: Text(context.tr('add_date_of_birth')),
                ),
            ]),
          ),
        ]),
      ),
    );
  }
}
