/// Data shapes returned by the backend. Parsing is tolerant: unknown fields are ignored,
/// missing optional fields become null.
library;

import 'branding.dart';
import 'launch_config.dart';
import 'prefs.dart';

import 'app_update.dart';

double toDouble(Object? v) => v is num ? v.toDouble() : double.tryParse('${v ?? ''}') ?? 0;
int toInt(Object? v) => v is num ? v.toInt() : int.tryParse('${v ?? ''}') ?? 0;
String? str(Object? v) => v?.toString();

/// A moment from the server stays in UTC (Fmt shows it in Indian time); a plain date such as 2026-12-28 stays that date.
DateTime? toDate(Object? v) => v == null ? null : DateTime.tryParse('$v');

class UserView {
  UserView({
    required this.id,
    required this.phone,
    required this.fullName,
    this.email,
    this.gender,
    this.dateOfBirth,
    this.roles = const {},
    this.preferredLanguage = 'en',
    this.themeMode = 'SYSTEM',
    this.accentColor,
    this.referralCode,
    this.testAccount = false,
  });

  final int id;
  final String phone;
  final String fullName;
  final String? email;
  final String? gender;
  final String? dateOfBirth;
  final Set<String> roles;
  final String preferredLanguage;
  final String themeMode;
  final String? accentColor;
  final String? referralCode;
  final bool testAccount;

  bool get isDriver => roles.contains('DRIVER');
  bool get isOperator => roles.contains('OPERATOR');

  factory UserView.fromJson(Map<String, dynamic> j) => UserView(
        id: toInt(j['id']),
        phone: '${j['phone'] ?? ''}',
        fullName: '${j['fullName'] ?? ''}',
        email: str(j['email']),
        gender: str(j['gender']),
        dateOfBirth: str(j['dateOfBirth']),
        roles: ((j['roles'] as List?) ?? const []).map((e) => '$e').toSet(),
        preferredLanguage: '${j['preferredLanguage'] ?? 'en'}',
        themeMode: '${j['themeMode'] ?? 'SYSTEM'}',
        accentColor: str(j['accentColor']),
        referralCode: str(j['referralCode']),
        testAccount: j['testAccount'] == true,
      );

  Map<String, dynamic> toJson() => {
        'id': id,
        'phone': phone,
        'fullName': fullName,
        'email': email,
        'gender': gender,
        'dateOfBirth': dateOfBirth,
        'roles': roles.toList(),
        'preferredLanguage': preferredLanguage,
        'themeMode': themeMode,
        'accentColor': accentColor,
        'referralCode': referralCode,
        'testAccount': testAccount,
      };
}

/// Date of birth rules (app-config "dateOfBirth"; Admin > System Configuration, category BIRTHDAY).
class DateOfBirthRules {
  const DateOfBirthRules({this.signup = 'OPTIONAL', this.locked = true, this.lockedNote, this.note});

  /// At sign-up: OPTIONAL, REQUIRED or OFF (not asked).
  final String signup;

  /// Once saved, only support can change it.
  final bool locked;
  final String? lockedNote;

  /// The birthday offer line; null while the offer is off.
  final String? note;

  factory DateOfBirthRules.fromJson(Object? j) => j is! Map
      ? const DateOfBirthRules()
      : DateOfBirthRules(
          signup: str(j['signup']) ?? 'OPTIONAL',
          locked: j['locked'] != false,
          lockedNote: str(j['lockedNote']),
          note: str(j['note']),
        );
}

/// Public app settings (/api/public/app-config). Defaults are safe if the call fails.
class AppConfig {
  AppConfig({
    required this.introEnabled,
    required this.defaultLanguage,
    required this.emergencyNumber,
    required this.supportPhone,
    required this.paymentMethods,
    required this.sandboxPayments,
    required this.developerCredit,
    required this.languages,
    this.minSupportedVersion = '0.1.0',
    this.latestRelease,
    this.environment = Prefs.buildEnvironment,
    this.branding = const BrandingConfig(),
    this.splash = const SplashConfig(),
    this.adminPortalUrl,
    this.operatorPortalUrl,
    this.customerWebsiteUrl,
    this.dateOfBirth = const DateOfBirthRules(),
    this.amenityLabels = const {},
    this.customerBooking = true,
    this.launch = const LaunchConfig(),
  });

  /// false = only Driver sign-up and Bus operator sign-up show (Admin > Launch offer).
  final bool customerBooking;
  final LaunchConfig launch;

  /// Names of bus facilities by code (Admin > Settings, bus.amenity.labels).
  final Map<String, String> amenityLabels;

  /// Date of birth at sign-up and in the profile, with the birthday offer line.
  final DateOfBirthRules dateOfBirth;

  /// Customer website address (https) from the server, for links such as "Promote my business".
  final String? customerWebsiteUrl;

  /// Staff web portal addresses from the server (https), for the admin / operator card in Profile.
  final String? adminPortalUrl;
  final String? operatorPortalUrl;

  /// Official brand text (central, Super Admin controlled) and splash animation settings.
  final BrandingConfig branding;
  final SplashConfig splash;

  /// TESTING, DEV or PRODUCTION, as the server reports it (the build's own value until the server answers).
  final String environment;

  final bool introEnabled;
  final String defaultLanguage;
  final String emergencyNumber;
  final String? supportPhone;
  final List<String> paymentMethods;
  final bool sandboxPayments;
  /// "Developed by" line in About (Admin > Website content > Footer); empty = hidden. Never on tickets or QR codes.
  final String developerCredit;
  final List<String> languages;
  final String minSupportedVersion;

  /// Newest app release published by the Super Admin (null when the backend does not say).
  final ReleaseInfo? latestRelease;

  factory AppConfig.fallback() => AppConfig(
        introEnabled: true,
        defaultLanguage: 'en',
        emergencyNumber: '112',
        supportPhone: null,
        // Server not reached yet: never advertise online payment or the sandbox (gap: sandbox fallback).
        paymentMethods: const ['CASH'],
        sandboxPayments: false,
        developerCredit: '',
        languages: const ['en', 'te', 'hi'],
      );

  /// Accepts both flat and nested shapes, because the endpoint is owned by another module.
  factory AppConfig.fromJson(Map<String, dynamic> j) {
    final fb = AppConfig.fallback();
    Object? pick(List<String> path) {
      Object? cur = j;
      for (final p in path) {
        if (cur is Map && cur.containsKey(p)) {
          cur = cur[p];
        } else {
          return null;
        }
      }
      return cur;
    }

    final intro = pick(['everlastingLoveIntro', 'enabled']) ?? pick(['introEnabled']) ?? pick(['intro', 'enabled']);
    final lang = pick(['defaultLanguage']) ?? pick(['languages', 'default']);
    final langs = pick(['languages']);
    final pm = pick(['paymentMethods']) ?? pick(['payment', 'methods']);
    final sb = pick(['paymentSandbox']) ?? pick(['sandboxPayments']);
    final em = pick(['emergencyNumber']) ?? pick(['safety', 'emergencyNumber']) ?? pick(['support', 'emergencyNumber']);
    final sp = pick(['supportPhone']) ?? pick(['support', 'phone']);
    final minV = pick(['minSupportedVersion']);
    List<String> langCodes() {
      final raw = langs is Map ? (langs['enabled'] ?? langs['list']) : langs;
      if (raw is List) {
        return raw.map((e) => e is Map ? '${e['code']}' : '$e').where((e) => e.isNotEmpty).toList();
      }
      return fb.languages;
    }

    return AppConfig(
      introEnabled: intro is bool ? intro : fb.introEnabled,
      defaultLanguage: lang is String ? lang : fb.defaultLanguage,
      emergencyNumber: em is String && em.isNotEmpty ? em : fb.emergencyNumber,
      supportPhone: sp is String && sp.isNotEmpty ? sp : null,
      paymentMethods: pm is List ? pm.map((e) => '$e').toList() : fb.paymentMethods,
      sandboxPayments: sb is bool ? sb : fb.sandboxPayments,
      developerCredit: pick(['developerCredit']) is String ? (pick(['developerCredit']) as String).trim() : fb.developerCredit,
      languages: langCodes(),
      minSupportedVersion: minV is String && minV.isNotEmpty ? minV : fb.minSupportedVersion,
      latestRelease: ReleaseInfo.fromJson(pick(['latestRelease'])),
      environment: pick(['environment']) is String ? (pick(['environment']) as String).toUpperCase() : fb.environment,
      branding: BrandingConfig.fromJson(pick(['branding'])),
      splash: SplashConfig.fromJson(pick(['splash'])),
      adminPortalUrl: pick(['portals', 'admin']) is String ? pick(['portals', 'admin']) as String : null,
      operatorPortalUrl: pick(['portals', 'operator']) is String ? pick(['portals', 'operator']) as String : null,
      customerWebsiteUrl: pick(['customerWebsite']) is String ? pick(['customerWebsite']) as String : null,
      dateOfBirth: DateOfBirthRules.fromJson(pick(['dateOfBirth'])),
      customerBooking: pick(['customerBooking']) != false,
      launch: LaunchConfig.fromJson(pick(['launch'])),
      amenityLabels: {
        if (pick(['amenityLabels']) case final Map m)
          for (final e in m.entries) '${e.key}': '${e.value}',
      },
    );
  }
}

class Payment {
  Payment({required this.ref, required this.amount, required this.status, required this.method, this.purpose, this.provider, this.providerOrderId});
  final String ref;
  final double amount;
  final String status;
  final String method;
  final String? purpose;
  final String? provider;

  /// The gateway's order id (Razorpay), needed to open its checkout.
  final String? providerOrderId;

  factory Payment.fromJson(Map<String, dynamic> j) => Payment(
        ref: '${j['paymentRef'] ?? ''}',
        amount: toDouble(j['amount']),
        status: '${j['status'] ?? ''}',
        method: '${j['method'] ?? ''}',
        purpose: str(j['purpose']),
        provider: str(j['provider']),
        providerOrderId: str(j['providerOrderId']),
      );
}

class AppNotification {
  AppNotification({required this.id, required this.title, required this.body, required this.createdAt, required this.read});
  final int id;
  final String title;
  final String body;
  final DateTime? createdAt;
  final bool read;

  factory AppNotification.fromJson(Map<String, dynamic> j) => AppNotification(
        id: toInt(j['id']),
        title: '${j['title'] ?? ''}',
        body: '${j['body'] ?? ''}',
        createdAt: toDate(j['createdAt']),
        read: j['readAt'] != null,
      );
}

class City {
  City(this.id, this.name, this.state, this.code, this.lat, this.lng,
      {this.busEnabled = true, this.friendlyRideEnabled = true, this.localRideEnabled = true, this.localRideVehicles});
  final int id;
  final String name;
  final String state;
  final String code;
  final double lat;
  final double lng;

  /// Admin > Cities switches ("BookTheBus on", "FriendlyRide on", "LocalRide on"). Missing in the answer = on.
  final bool busEnabled;
  final bool friendlyRideEnabled;
  final bool localRideEnabled;

  /// LocalRide vehicle types with a fare in Admin > Pricing (BIKE, AUTO, CAB). Null = the server did not say.
  final List<String>? localRideVehicles;

  factory City.fromJson(Map<String, dynamic> j) =>
      City(toInt(j['id']), '${j['name']}', '${j['state'] ?? ''}', '${j['code'] ?? ''}', toDouble(j['latitude']), toDouble(j['longitude']),
          busEnabled: j['busEnabled'] != false,
          friendlyRideEnabled: j['friendlyRideEnabled'] != false,
          localRideEnabled: j['localRideEnabled'] != false,
          localRideVehicles: (j['localRideVehicles'] as List?)?.map((v) => '$v').toList());
}
