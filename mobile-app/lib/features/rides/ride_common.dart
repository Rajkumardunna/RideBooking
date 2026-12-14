import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/widgets.dart';

/// Creates a trip-share link (POST /api/rides/share) for rideType LOCAL or FRIENDLY.
/// Optionally an SMS goes to the contact (the backend uses its SMS provider; in testing it is only logged).
Future<void> shareTrip(BuildContext context, String rideType, int rideId) async {
  final s = context.read<AppState>();
  final name = await promptText(context, title: context.tr('share_with_name'), requiredField: false);
  if (name == null || !context.mounted) return;
  String? phone;
  if (name.isNotEmpty) {
    phone = await promptText(context, title: context.tr('mobile_number'), keyboard: TextInputType.phone, requiredField: false);
    if (!context.mounted) return;
    if (phone != null && phone.isNotEmpty && !Fmt.validPhone(phone)) {
      showInfo(context, context.tr('validation_phone'));
      return;
    }
  }
  try {
    final r = await s.api.post('/api/rides/share', {
      'rideType': rideType,
      'rideId': rideId,
      if (name.isNotEmpty) 'contactName': name,
      if (phone != null && phone.isNotEmpty) 'contactPhone': phone,
    }) as Map<String, dynamic>;
    // The server returns the customer website's share page when it knows that address; older servers do not.
    final link = str(r['shareUrl']) ?? '${s.prefs.serverUrl}/api/public/share/${r['token']}';
    if (!context.mounted) return;
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(ctx.tr('share_trip')),
        content: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          SelectableText(link),
          const SizedBox(height: 8),
          Text(ctx.tr('share_valid_until', {'time': Fmt.dateTime(toDate(r['expiresAt']))}), style: Theme.of(ctx).textTheme.bodySmall),
        ]),
        actions: [
          TextButton(
            onPressed: () {
              Clipboard.setData(ClipboardData(text: link));
              Navigator.pop(ctx);
              showInfo(context, context.tr('copied'));
            },
            child: Text(ctx.tr('copy')),
          ),
        ],
      ),
    );
  } catch (e) {
    if (context.mounted) showError(context, e);
  }
}

/// Rates a completed ride (1-5 stars + comment). [toUserId] is needed when a driver rates a passenger.
Future<void> rateRide(BuildContext context, String rideType, int rideId, {int? toUserId}) async {
  int stars = 5;
  final c = TextEditingController();
  final ok = await showDialog<bool>(
    context: context,
    builder: (ctx) => StatefulBuilder(
      builder: (ctx, set) => AlertDialog(
        title: Text(ctx.tr('rate')),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (var i = 1; i <= 5; i++)
              IconButton(
                tooltip: '$i',
                onPressed: () => set(() => stars = i),
                icon: Icon(i <= stars ? Icons.star_rounded : Icons.star_outline_rounded, color: Colors.amber, size: 32),
              ),
          ]),
          TextField(controller: c, maxLength: 500, decoration: InputDecoration(hintText: ctx.tr('comment_optional'))),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(ctx.tr('cancel'))),
          FilledButton(
              style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
              onPressed: () => Navigator.pop(ctx, true),
              child: Text(ctx.tr('submit'))),
        ],
      ),
    ),
  );
  if (ok != true || !context.mounted) return;
  try {
    await context.read<AppState>().api.post('/api/rides/ratings', {
      'rideType': rideType,
      'rideId': rideId,
      'toUserId': ?toUserId,
      'rating': stars,
      if (c.text.trim().isNotEmpty) 'comment': c.text.trim(),
    });
    if (context.mounted) showInfo(context, context.tr('thanks_rating'));
  } catch (e) {
    if (context.mounted) showError(context, e);
  }
}

/// Reasons accepted by POST /api/safety/reports.
const reportReasons = ['UNSAFE_DRIVING', 'HARASSMENT', 'FRAUD', 'RUDE_BEHAVIOUR', 'NO_SHOW', 'OTHER'];

/// Report the other person of a ride to the safety team and, optionally, block them
/// (a blocked person is never matched with you again). rideType is LOCAL_RIDE, FRIENDLY_RIDE or BUS.
Future<void> reportUser(BuildContext context, {required int userId, required String rideType, required int rideId}) async {
  var reason = reportReasons.first;
  var block = true;
  final c = TextEditingController();
  final ok = await showDialog<bool>(
    context: context,
    builder: (ctx) => StatefulBuilder(
      builder: (ctx, set) => AlertDialog(
        title: Text(ctx.tr('report_block')),
        content: SingleChildScrollView(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            DropdownButtonFormField<String>(
              initialValue: reason,
              decoration: InputDecoration(labelText: ctx.tr('report_reason')),
              items: [for (final r in reportReasons) DropdownMenuItem(value: r, child: Text(ctx.tr('report_reason_$r')))],
              onChanged: (v) => set(() => reason = v ?? reason),
            ),
            TextField(controller: c, maxLength: 2000, maxLines: 3, decoration: InputDecoration(hintText: ctx.tr('report_details_optional'))),
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              value: block,
              onChanged: (v) => set(() => block = v ?? false),
              title: Text(ctx.tr('report_also_block')),
            ),
          ]),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(ctx.tr('cancel'))),
          FilledButton(
              style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
              onPressed: () => Navigator.pop(ctx, true),
              child: Text(ctx.tr('submit'))),
        ],
      ),
    ),
  );
  if (ok != true || !context.mounted) return;
  final api = context.read<AppState>().api;
  try {
    await api.post('/api/safety/reports', {
      'reportedUserId': userId,
      'rideType': rideType,
      'rideId': rideId,
      'reason': reason,
      if (c.text.trim().isNotEmpty) 'details': c.text.trim(),
    });
    if (block) await api.post('/api/safety/blocks', {'userId': userId, 'reason': reason});
    if (context.mounted) showInfo(context, context.tr(block ? 'report_sent_blocked' : 'report_sent'));
  } catch (e) {
    if (context.mounted) showError(context, e);
  }
}
