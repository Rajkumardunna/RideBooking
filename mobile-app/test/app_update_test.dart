import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:ridebokking/core/app_update.dart';
import 'package:ridebokking/core/models.dart';

void main() {
  group('App version', () {
    test('matches the version in pubspec.yaml', () {
      final line = File('pubspec.yaml').readAsLinesSync().firstWhere((l) => l.startsWith('version:'));
      expect(line.split(':')[1].trim(), '$appVersion+$appBuild');
    });

    test('compares versions part by part', () {
      expect(compareVersions('0.1.0', '0.1.0'), 0);
      expect(compareVersions('0.2.0', '0.1.9'), 1);
      expect(compareVersions('0.10.0', '0.9.0'), 1);
      expect(compareVersions('1.0', '1.0.0'), 0);
      expect(compareVersions('0.1.0', '0.1.1'), -1);
    });
  });

  group('Update notice', () {
    ReleaseInfo r(Map<String, Object?> j) => ReleaseInfo.fromJson({'version': '0.2.0', 'build': 2, 'channel': 'TESTING', ...j})!;

    test('reads the release published by the Super Admin', () {
      final cfg = AppConfig.fromJson(jsonDecode(
          '{"minSupportedVersion":"0.1.0","latestRelease":{"version":"0.2.0","build":2,"channel":"TESTING","releaseNotes":"Faster search",'
          '"apkUrl":"https://example.org/rb.apk","sha256":"${'a' * 64}"}}') as Map<String, dynamic>);
      expect(cfg.minSupportedVersion, '0.1.0');
      expect(cfg.latestRelease!.version, '0.2.0');
      expect(cfg.latestRelease!.build, 2);
      expect(cfg.latestRelease!.notes, 'Faster search');
      expect(cfg.latestRelease!.sha256, 'a' * 64);
      expect(AppConfig.fromJson({}).latestRelease, isNull);
      expect(ReleaseInfo.fromJson({'build': 3}), isNull);
    });

    test('says available, required or up to date', () {
      expect(updateStatus(null, '0.1.0', version: '0.1.0', build: 1), UpdateStatus.upToDate);
      expect(updateStatus(r({'version': '0.1.0', 'build': 1}), '0.1.0', version: '0.1.0', build: 1), UpdateStatus.upToDate);
      expect(updateStatus(r({}), '0.1.0', version: '0.1.0', build: 1), UpdateStatus.available);
      // same version name but a higher build number is still an update
      expect(updateStatus(r({'version': '0.1.0', 'build': 5}), '0.1.0', version: '0.1.0', build: 1), UpdateStatus.available);
      expect(updateStatus(r({}), '0.2.0', version: '0.1.0', build: 1), UpdateStatus.required);
      // an older release is never offered
      expect(updateStatus(r({'version': '0.0.9', 'build': 0}), '0.0.1', version: '0.1.0', build: 1), UpdateStatus.upToDate);
    });

    test('only opens safe download links', () {
      expect(r({'apkUrl': 'https://example.org/rb.apk'}).downloadUri.toString(), 'https://example.org/rb.apk');
      expect(r({'apkUrl': 'http://192.168.1.5:8000/rb.apk'}).downloadUri, isNotNull);
      expect(r({'apkUrl': 'http://example.org/rb.apk', 'channel': 'PRODUCTION'}).downloadUri, isNull);
      expect(r({'apkUrl': 'javascript:alert(1)'}).downloadUri, isNull);
      expect(r({'apkUrl': 'file:///sdcard/x.apk'}).downloadUri, isNull);
      expect(r({}).downloadUri, isNull);
    });
  });
}
