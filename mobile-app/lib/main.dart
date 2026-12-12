import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import 'app.dart';
import 'core/app_state.dart';
import 'core/prefs.dart';
import 'core/token_store.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final prefs = await Prefs.load();
  final state = AppState(prefs: prefs, tokens: SecureTokenStore());
  runApp(ChangeNotifierProvider.value(value: state, child: const RideBokkingApp()));
  await state.init();
}
