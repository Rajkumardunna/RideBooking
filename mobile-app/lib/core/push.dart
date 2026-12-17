/// Push notifications (Firebase Cloud Messaging).
///
/// The server side is complete (POST /api/me/push-token stores the token on the current login; logout and
/// "log out this device" stop pushes; tokens Firebase reports as invalid are removed; a new LocalRide request is
/// pushed with type=RIDE_OFFER on the ringing channel "ride_offers", see MainActivity.kt).
///
/// Firebase is switched on by the build, without a google-services.json file: the four values of the owner's
/// Firebase Android app are passed as --dart-define (GitHub repository variables in the DEV build):
/// RB_FIREBASE_API_KEY, RB_FIREBASE_APP_ID, RB_FIREBASE_SENDER_ID, RB_FIREBASE_PROJECT_ID.
/// Without them [initPush] does nothing and the app works as before (in-app notifications only).
library;

import 'dart:async';
import 'dart:io' show Platform;

import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart' show kIsWeb;

import 'api_client.dart';

const _fbApiKey = String.fromEnvironment('RB_FIREBASE_API_KEY');
const _fbAppId = String.fromEnvironment('RB_FIREBASE_APP_ID');
const _fbSenderId = String.fromEnvironment('RB_FIREBASE_SENDER_ID');
const _fbProjectId = String.fromEnvironment('RB_FIREBASE_PROJECT_ID');

/// True when this build carries the Firebase settings (all four values).
bool get firebaseConfigured =>
    _fbApiKey.isNotEmpty && _fbAppId.isNotEmpty && _fbSenderId.isNotEmpty && _fbProjectId.isNotEmpty;

/// Data of pushes that arrive while the app is open (for example {type: RIDE_OFFER, rideId: 12}).
final StreamController<Map<String, dynamic>> pushMessages = StreamController<Map<String, dynamic>>.broadcast();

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

class FirebasePushTokens implements PushTokenSource {
  const FirebasePushTokens();
  @override
  // The registration-token API is still the default on Android (the newer FID registration is off unless enabled
  // in the manifest, and the server sends to tokens).
  // ignore: deprecated_member_use
  Future<String?> token() => FirebaseMessaging.instance.getToken();
}

bool _pushStarted = false;

/// Starts Firebase push on Android when this build has the Firebase settings. Never throws.
/// [onToken] is called when Firebase gives a token (and when it changes) so it can be sent to the server
/// for the signed-in login.
Future<bool> initPush({required Future<void> Function() onToken}) async {
  if (_pushStarted || kIsWeb || !firebaseConfigured) return false;
  try {
    if (!Platform.isAndroid) return false;
    await Firebase.initializeApp(
      options: const FirebaseOptions(
        apiKey: _fbApiKey,
        appId: _fbAppId,
        messagingSenderId: _fbSenderId,
        projectId: _fbProjectId,
      ),
    );
    _pushStarted = true;
    pushTokens = const FirebasePushTokens();
    // Android 13+: the "allow notifications" prompt (needed for ride request alerts on a locked phone).
    await FirebaseMessaging.instance.requestPermission(alert: true, sound: true, badge: true);
    // ignore: deprecated_member_use
    FirebaseMessaging.instance.onTokenRefresh.listen((_) => onToken());
    FirebaseMessaging.onMessage.listen((m) => pushMessages.add(Map<String, dynamic>.from(m.data)));
    FirebaseMessaging.onMessageOpenedApp.listen((m) => pushMessages.add({...m.data, 'opened': 'true'}));
    final first = await FirebaseMessaging.instance.getInitialMessage();
    if (first != null) pushMessages.add({...first.data, 'opened': 'true'});
    await onToken();
    return true;
  } catch (_) {
    return false;
  }
}
