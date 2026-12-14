/// Push notification token hook.
///
/// The server side is complete (POST /api/me/push-token stores the token on the current login; logout and
/// "log out this device" stop pushes; tokens Firebase reports as invalid are removed). This build has no Firebase SDK
/// because it needs the owner's Firebase project (google-services.json). Until then [pushTokens] returns null and
/// nothing is sent. To switch on: add firebase_core + firebase_messaging, set [pushTokens] to a source that returns
/// FirebaseMessaging.instance.getToken(), and listen to onTokenRefresh → [registerPushToken].
/// In-app notifications (the bell / Alerts screen) work without push.
library;

import 'api_client.dart';

abstract class PushTokenSource {
  /// The device's push token, or null when push is not available on this build.
  Future<String?> token();
}

class NoPushTokens implements PushTokenSource {
  const NoPushTokens();
  @override
  Future<String?> token() async => null;
}

/// Replace in main() once Firebase is configured (and in tests).
PushTokenSource pushTokens = const NoPushTokens();

/// Sends the token to the server for the signed-in login. Never throws: push is optional.
Future<bool> registerPushToken(ApiClient api, {PushTokenSource? source}) async {
  try {
    final t = await (source ?? pushTokens).token();
    if (t == null || t.isEmpty || t.length > 300) return false;
    await api.post('/api/me/push-token', {'token': t});
    return true;
  } catch (_) {
    return false;
  }
}
