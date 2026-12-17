import 'dart:async';
import 'dart:io' show Platform;

import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:geolocator/geolocator.dart';

/// Keeps a driver reachable while the phone is locked or another app is open.
///
/// While the driver is online, Android runs a small foreground service ("You are online" notification) that streams
/// the location. That keeps the app's process awake, so location updates keep reaching the server (the driver is not
/// dropped from matching after 2 minutes) and a new ride request still rings. Stopped when the driver goes offline
/// or leaves the dashboard. Android only; elsewhere it does nothing.
class DriverKeepAlive {
  StreamSubscription<Position>? _sub;
  Position? last;

  static bool get supported => !kIsWeb && Platform.isAndroid;

  bool get running => _sub != null;

  void start({required String title, required String text, void Function(Position p)? onPosition}) {
    if (_sub != null || !supported) return;
    try {
      _sub = Geolocator.getPositionStream(
        locationSettings: AndroidSettings(
          accuracy: LocationAccuracy.high,
          distanceFilter: 0,
          intervalDuration: const Duration(seconds: 15),
          foregroundNotificationConfig: ForegroundNotificationConfig(
            notificationTitle: title,
            notificationText: text,
            notificationChannelName: 'Driver online',
            enableWakeLock: true,
            setOngoing: true,
          ),
        ),
      ).listen((p) {
        last = p;
        onPosition?.call(p);
      }, onError: (_) => stop());
    } catch (_) {
      _sub = null;
    }
  }

  void stop() {
    unawaited(_sub?.cancel());
    _sub = null;
  }
}
