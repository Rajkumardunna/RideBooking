/// App version and the update notice.
///
/// The backend publishes the newest release in /api/public/app-config ("latestRelease"), set by the
/// Super Admin. The app only tells the user and opens the download link: Android itself then asks the
/// user to confirm the install and checks that the new APK has the same package name and signing key.
/// Nothing is installed silently, and the user's data and sign-in stay because it is an in-place update.
library;

/// Keep in step with `version:` in pubspec.yaml (a unit test checks this).
const appVersion = '0.3.0';

/// The build number of this APK. The DEV build workflow passes its run number with
/// `--build-number` (Android versionCode) and `--dart-define=RB_BUILD_NUMBER`, so every APK it builds
/// has a higher number than the last one. A local build without the define uses the pubspec number.
const appBuild = int.fromEnvironment('RB_BUILD_NUMBER', defaultValue: 6);

/// Compares "1.2.3" style versions. Missing or non-numeric parts count as 0.
int compareVersions(String a, String b) {
  List<int> parts(String v) => v.split('.').map((p) => int.tryParse(p.trim()) ?? 0).toList();
  final x = parts(a), y = parts(b);
  for (var i = 0; i < 3; i++) {
    final p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
    if (p != q) return p < q ? -1 : 1;
  }
  return 0;
}

class ReleaseInfo {
  const ReleaseInfo({required this.version, required this.build, required this.channel, this.minBuild = 0, this.notes, this.apkUrl, this.sha256});

  final String version;
  final int build;

  /// Apps with a lower build number must update (Super Admin setting app.min_build; 0 = none).
  final int minBuild;
  final String channel;
  final String? notes;
  final String? apkUrl;
  final String? sha256;

  static ReleaseInfo? fromJson(Object? j) {
    if (j is! Map) return null;
    final v = j['version'];
    if (v is! String || v.isEmpty) return null;
    final b = j['build'];
    final mb = j['minBuild'];
    String? text(Object? o) => o is String && o.trim().isNotEmpty ? o.trim() : null;
    return ReleaseInfo(
      version: v,
      build: b is int ? b : int.tryParse('$b') ?? 0,
      minBuild: mb is int ? mb : int.tryParse('${mb ?? ''}') ?? 0,
      channel: text(j['channel']) ?? 'TESTING',
      notes: text(j['releaseNotes']),
      apkUrl: text(j['apkUrl']),
      sha256: text(j['sha256']),
    );
  }

  /// Newer when the build number or the version is higher than the installed one.
  bool isNewerThan(String version, int build) => this.build > build || compareVersions(this.version, version) > 0;

  /// The download link, only if it is safe to open: https always, http only for testing builds.
  Uri? get downloadUri {
    final u = apkUrl == null ? null : Uri.tryParse(apkUrl!);
    if (u == null || u.host.isEmpty) return null;
    if (u.scheme == 'https') return u;
    if (u.scheme == 'http' && channel == 'TESTING') return u;
    return null;
  }
}

enum UpdateStatus { upToDate, available, required }

/// [minSupported] (version) and [ReleaseInfo.minBuild] come from the backend: older apps must update.
UpdateStatus updateStatus(ReleaseInfo? latest, String minSupported, {String version = appVersion, int build = appBuild}) {
  if (latest == null || !latest.isNewerThan(version, build)) return UpdateStatus.upToDate;
  final tooOld = compareVersions(version, minSupported) < 0 || build < latest.minBuild;
  return tooOld ? UpdateStatus.required : UpdateStatus.available;
}
