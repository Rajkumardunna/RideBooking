import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/core/app_update.dart';
import 'package:ridebokking/core/models.dart';
import 'package:ridebokking/features/settings/app_update_ui.dart';

import 'helpers.dart';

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
      expect(cfg.latestRelease!.minBuild, 0);
      expect(r({'minBuild': 12}).minBuild, 12);
      expect(r({'minBuild': '7'}).minBuild, 7);
    });

    test('says available, required or up to date', () {
      expect(updateStatus(null, '0.1.0', version: '0.1.0', build: 1), UpdateStatus.upToDate);
      expect(updateStatus(r({'version': '0.1.0', 'build': 1}), '0.1.0', version: '0.1.0', build: 1), UpdateStatus.upToDate);
      expect(updateStatus(r({}), '0.1.0', version: '0.1.0', build: 1), UpdateStatus.available);
      // same version name but a higher build number is still an update
      expect(updateStatus(r({'version': '0.1.0', 'build': 5}), '0.1.0', version: '0.1.0', build: 1), UpdateStatus.available);
      expect(updateStatus(r({}), '0.2.0', version: '0.1.0', build: 1), UpdateStatus.required);
      // force update by build number (Super Admin app.min_build): builds below it must update
      expect(updateStatus(r({'version': '0.3.0', 'build': 30, 'minBuild': 25}), '0.1.0', version: '0.3.0', build: 24), UpdateStatus.required);
      expect(updateStatus(r({'version': '0.3.0', 'build': 30, 'minBuild': 25}), '0.1.0', version: '0.3.0', build: 25), UpdateStatus.available);
      expect(updateStatus(r({'version': '0.3.0', 'build': 30, 'minBuild': 0}), '0.1.0', version: '0.3.0', build: 6), UpdateStatus.available);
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

  group('Update dialog', () {
    Future<void> open(WidgetTester t, ReleaseInfo r, {required bool required}) async {
      final s = await makeState();
      await t.pumpWidget(wrap(s, Builder(builder: (c) => Scaffold(body: Center(child: TextButton(
          onPressed: () => showUpdateDialog(c, r, required: required), child: const Text('open')))))));
      await t.pumpAndSettle();
      await t.tap(find.text('open'));
      await t.pumpAndSettle();
    }

    const r = ReleaseInfo(version: '0.3.0', build: 30, channel: 'DEV', minBuild: 30, apkUrl: 'https://example.org/rb.apk');

    testWidgets('an update that is not required can be put off', (t) async {
      await open(t, r, required: false);
      expect(find.byKey(const Key('update_dialog')), findsOneWidget);
      expect(find.byKey(const Key('update_download')), findsOneWidget);
      await t.tap(find.byKey(const Key('update_later')));
      await t.pumpAndSettle();
      expect(find.byKey(const Key('update_dialog')), findsNothing);
    });

    testWidgets('a forced update has no Later button and Back does not close it', (t) async {
      await open(t, r, required: true);
      expect(find.byKey(const Key('update_later')), findsNothing);
      expect(find.byKey(const Key('update_download')), findsOneWidget);
      expect(find.textContaining('can no longer be used'), findsOneWidget);
      await t.binding.handlePopRoute();
      await t.pumpAndSettle();
      expect(find.byKey(const Key('update_dialog')), findsOneWidget);
    });

    testWidgets('a forced update without a download link can still be closed', (t) async {
      await open(t, const ReleaseInfo(version: '0.3.0', build: 30, channel: 'DEV', minBuild: 30), required: true);
      expect(find.byKey(const Key('update_download')), findsNothing);
      await t.tap(find.byKey(const Key('update_later')));
      await t.pumpAndSettle();
      expect(find.byKey(const Key('update_dialog')), findsNothing);
    });
  });
}
