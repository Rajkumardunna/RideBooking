import 'dart:math' as math;

import 'package:flutter/foundation.dart' show listEquals;

import 'models.dart';

/// Which services the customer app shows (home tiles, "Where are you going?", My Trips tabs).
///
/// Comes from the Admin > Cities switches ("BookTheBus on", "FriendlyRide on", "LocalRide on") of the active cities
/// in /api/public/cities. The backend still refuses a booking where a service is off; this only hides it.
class ServiceAvailability {
  const ServiceAvailability({this.bus = true, this.friendlyRide = true, this.localRide = true, this.localVehicles = allVehicles});

  /// Before the city list has loaded, or when it could not be loaded: show everything (the old behaviour).
  static const all = ServiceAvailability();

  /// How far from the phone a city may be and still count as "the user's city".
  static const nearbyKm = 50.0;

  final bool bus;
  final bool friendlyRide;
  final bool localRide;

  static const allVehicles = ['BIKE', 'AUTO', 'CAB'];

  /// LocalRide vehicle types offered near the user (Admin > Pricing: an active fare), in the order Bike, Auto, Cab.
  final List<String> localVehicles;

  /// Rules:
  /// - BookTheBus is between cities (any From city), so it shows while at least one active city has it on.
  /// - LocalRide and FriendlyRide start where the user is. With a known location they show only when a city
  ///   within [nearbyKm] has them on. Without a location they show while at least one active city has them on.
  /// An empty list (no active cities at all) hides nothing, so the app never ends up blank by mistake.
  factory ServiceAvailability.from(List<City> cities, {double? lat, double? lng}) {
    if (cities.isEmpty) return all;
    final known = lat != null && lng != null && !(lat == 0 && lng == 0);
    final near = known ? cities.where((c) => distanceKm(lat, lng, c.lat, c.lng) <= nearbyKm).toList() : cities;
    final local = near.where((c) => c.localRideEnabled).toList();
    // A city whose vehicles are not known (older server) counts as having all of them.
    final vehicles = local.isEmpty
        ? allVehicles
        : allVehicles.where((v) => local.any((c) => c.localRideVehicles?.contains(v) ?? true)).toList();
    return ServiceAvailability(
      bus: cities.any((c) => c.busEnabled),
      friendlyRide: near.any((c) => c.friendlyRideEnabled),
      localRide: local.isNotEmpty,
      localVehicles: vehicles,
    );
  }

  @override
  bool operator ==(Object other) =>
      other is ServiceAvailability && other.bus == bus && other.friendlyRide == friendlyRide && other.localRide == localRide &&
      listEquals(other.localVehicles, localVehicles);

  @override
  int get hashCode => Object.hash(bus, friendlyRide, localRide, Object.hashAll(localVehicles));
}

/// Straight-line distance in km (haversine).
double distanceKm(double lat1, double lng1, double lat2, double lng2) {
  const r = 6371.0;
  double rad(double d) => d * math.pi / 180;
  final dLat = rad(lat2 - lat1), dLng = rad(lng2 - lng1);
  final a = math.sin(dLat / 2) * math.sin(dLat / 2) +
      math.cos(rad(lat1)) * math.cos(rad(lat2)) * math.sin(dLng / 2) * math.sin(dLng / 2);
  return 2 * r * math.asin(math.min(1, math.sqrt(a)));
}
