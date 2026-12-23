// ignore_for_file: depend_on_referenced_packages
import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:geolocator/geolocator.dart';
import 'package:ridebokking/features/support/sos_screen.dart';

Position _pos(double lat) => Position(
    latitude: lat, longitude: 78.4, timestamp: DateTime(2026), accuracy: 30, altitude: 0, altitudeAccuracy: 0,
    heading: 0, headingAccuracy: 0, speed: 0, speedAccuracy: 0);

/// A phone whose exact (GPS) fix never comes, like a Wi-Fi tablet indoors.
class FakeGeo extends GeolocatorPlatform {
  bool serviceOn = true;
  LocationPermission permission = LocationPermission.whileInUse;
  Position? approximate;
  Position? lastKnown;
  int permissionAsks = 0;
  Future<Position> Function()? onAsk;
  final asked = <LocationAccuracy>[];

  @override
  Future<bool> isLocationServiceEnabled() async => serviceOn;
  @override
  Future<LocationPermission> checkPermission() async => permission;
  @override
  Future<LocationPermission> requestPermission() async {
    permissionAsks++;
    return permission;
  }
  @override
  Future<Position> getCurrentPosition({LocationSettings? locationSettings}) {
    final a = locationSettings?.accuracy ?? LocationAccuracy.best;
    asked.add(a);
    if (locationSettings is AndroidSettings) return Future.error(const LocationServiceDisabledException());
    if (onAsk != null) return onAsk!();
    if (a == LocationAccuracy.high) return Future.error(TimeoutException('no GPS'));
    return approximate != null ? Future.value(approximate) : Future.error(TimeoutException('no network fix'));
  }
  @override
  Future<Position?> getLastKnownPosition({bool forceLocationManager = false}) async => lastKnown;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  late FakeGeo geo;
  const channel = MethodChannel('ridebokking/location');
  void phone({required bool on, required bool network}) =>
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (_) async => {'on': on, 'network': network});
  tearDown(() => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel, null));
  setUp(() => GeolocatorPlatform.instance = geo = FakeGeo());

  test('no exact fix: uses the approximate (Wi-Fi / network) location', () async {
    geo.approximate = _pos(17.4);
    final p = await currentPosition();
    expect(p?.latitude, 17.4);
    expect(lastLocationProblem, isNull);
    expect(geo.asked, [LocationAccuracy.high, LocationAccuracy.low]);
  });

  test('no fix at all: uses the last known location', () async {
    geo.lastKnown = _pos(16.5);
    expect((await currentPosition())?.latitude, 16.5);
    expect(lastLocationProblem, isNull);
  });

  test('nothing found: says not found (not "location is off")', () async {
    expect(await currentPosition(), isNull);
    expect(lastLocationProblem, LocationProblem.noFix);
  });

  test('Location switch off and permission refused are told apart', () async {
    geo.serviceOn = false;
    expect(await currentPosition(), isNull);
    expect(lastLocationProblem, LocationProblem.serviceOff);
    geo.serviceOn = true;
    geo.permission = LocationPermission.deniedForever;
    expect(await currentPosition(), isNull);
    expect(lastLocationProblem, LocationProblem.deniedForever);
  });

  test('tablet: Location is on but Location Accuracy is off: not "Location is off"', () async {
    geo.serviceOn = false; // what the plugin says on such a tablet
    phone(on: true, network: false);
    geo.onAsk = () => Future.error(const LocationServiceDisabledException()); // "No thanks" on Google's box
    expect(await currentPosition(), isNull);
    expect(lastLocationProblem, LocationProblem.accuracyOff);
  });

  test('tablet: OK on the Location Accuracy box gives the location', () async {
    geo.serviceOn = false;
    phone(on: true, network: false);
    geo.onAsk = () async => _pos(17.4);
    expect((await currentPosition())?.latitude, 17.4);
    expect(lastLocationProblem, isNull);
  });

  test('quiet: never asks permission and never opens the accuracy box', () async {
    phone(on: true, network: false);
    expect(await currentPosition(quiet: true), isNull);
    expect(geo.asked, [LocationAccuracy.high]); // only Android's own location service, which shows no box
    geo.permission = LocationPermission.denied;
    expect(await currentPosition(quiet: true), isNull);
    expect(geo.permissionAsks, 0);
    expect(lastLocationProblem, LocationProblem.denied);
  });

  test('Location switch really off', () async {
    phone(on: false, network: false);
    expect(await currentPosition(), isNull);
    expect(lastLocationProblem, LocationProblem.serviceOff);
    expect(geo.asked, isEmpty);
  });
}
