import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/api_client.dart';
import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';

/// In-app notification inbox (push is not set up yet: no Firebase project).
class NotificationsScreen extends StatelessWidget {
  const NotificationsScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('nav_alerts'))),
      body: AsyncView<List<AppNotification>>(
        load: () async => ApiClient.items(await api.get('/api/notifications')).map(AppNotification.fromJson).toList(),
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_notifications'),
        emptyIcon: Icons.notifications_off_outlined,
        builder: (context, list, reload) => RefreshIndicator(
          onRefresh: reload,
          child: ListView.separated(
            padding: const EdgeInsets.all(RbSpace.md),
            itemCount: list.length,
            separatorBuilder: (_, _) => const SizedBox(height: 8),
            itemBuilder: (context, i) {
              final n = list[i];
              return InfoCard(
                onTap: n.read
                    ? null
                    : () async {
                        await api.post('/api/notifications/${n.id}/read').catchError((_) => null);
                        await reload();
                      },
                child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Icon(n.read ? Icons.mark_email_read_outlined : Icons.circle,
                      size: n.read ? 22 : 12, color: n.read ? null : Theme.of(context).colorScheme.primary),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(n.title, style: TextStyle(fontWeight: n.read ? FontWeight.w500 : FontWeight.w800)),
                      const SizedBox(height: 4),
                      Text(n.body),
                      const SizedBox(height: 4),
                      Text(Fmt.dateTime(n.createdAt), style: Theme.of(context).textTheme.bodySmall),
                    ]),
                  ),
                ]),
              );
            },
          ),
        ),
      ),
    );
  }
}
