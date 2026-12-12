import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Where login tokens are kept.
abstract class TokenStore {
  Future<String?> access();
  Future<String?> refresh();
  Future<void> save(String access, String refresh);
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
  Future<void> clear() async {
    _access = null;
    _refresh = null;
    await _s.delete(key: 'rb_access');
    await _s.delete(key: 'rb_refresh');
  }
}

/// For tests.
class MemoryTokenStore implements TokenStore {
  String? a;
  String? r;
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
  Future<void> clear() async {
    a = null;
    r = null;
  }
}
