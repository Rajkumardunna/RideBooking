import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Where login tokens are kept.
abstract class TokenStore {
  Future<String?> access();
  Future<String?> refresh();
  Future<void> save(String access, String refresh);

  /// The signed-in person's last known profile (JSON), so Skip on the splash can open the app before the server
  /// answers. Kept beside the tokens and removed with them by [clear].
  Future<String?> profile();
  Future<void> saveProfile(String json);
  Future<void> clear();
}

/// Phone keystore / keychain (encrypted).
class SecureTokenStore implements TokenStore {
  final _s = const FlutterSecureStorage();
  String? _access;
  String? _refresh;

  @override
  Future<String?> access() async => _access ??= await _s.read(key: 'rb_access');

  @override
  Future<String?> refresh() async => _refresh ??= await _s.read(key: 'rb_refresh');

  @override
  Future<void> save(String access, String refresh) async {
    _access = access;
    _refresh = refresh;
    await _s.write(key: 'rb_access', value: access);
    await _s.write(key: 'rb_refresh', value: refresh);
  }

  @override
  Future<String?> profile() => _s.read(key: 'rb_profile');

  @override
  Future<void> saveProfile(String json) => _s.write(key: 'rb_profile', value: json);

  @override
  Future<void> clear() async {
    _access = null;
    _refresh = null;
    await _s.delete(key: 'rb_access');
    await _s.delete(key: 'rb_refresh');
    await _s.delete(key: 'rb_profile');
  }
}

/// For tests.
class MemoryTokenStore implements TokenStore {
  String? a;
  String? r;
  String? p;
  @override
  Future<String?> access() async => a;
  @override
  Future<String?> refresh() async => r;
  @override
  Future<void> save(String access, String refresh) async {
    a = access;
    r = refresh;
  }

  @override
  Future<String?> profile() async => p;

  @override
  Future<void> saveProfile(String json) async => p = json;

  @override
  Future<void> clear() async {
    a = null;
    r = null;
    p = null;
  }
}
