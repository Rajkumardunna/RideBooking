import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:http/http.dart' as http;

import 'token_store.dart';

/// Error from the backend: {code, message, details}. [code] is stable and can be translated.
class ApiException implements Exception {
  ApiException(this.status, this.code, this.message, [this.details]);
  final int status;
  final String code;
  final String message;
  final Map<String, dynamic>? details;

  /// No answer from the server: offline, unreachable, or too slow ([isTimeout]).
  bool get isNetwork => status == 0;

  /// The server did not answer in time (for example a hosted DEV server waking up after a quiet period).
  bool get isTimeout => status == 0 && code == 'TIMEOUT';

  @override
  String toString() => '$code: $message';
}

/// Talks to the RideBokking backend.
/// - Adds "Authorization: Bearer" automatically.
/// - On 401 it tries the refresh token once, then repeats the call.
/// - If refresh fails, [onSessionExpired] is called (the app shows the login screen).
class ApiClient {
  ApiClient({required this.baseUrl, required this.tokens, http.Client? client, this.language = 'en',
      this.timeout = const Duration(seconds: 25), this.retryDelay = const Duration(seconds: 2)})
      : _http = client ?? http.Client();

  /// How long one request may take.
  final Duration timeout;

  /// Pause before the single automatic retry of a read (GET) that got no answer.
  final Duration retryDelay;

  String Function() baseUrl;
  final TokenStore tokens;
  final http.Client _http;
  String language;
  void Function()? onSessionExpired;
  Future<void>? _refreshing;


  Uri uri(String path, [Map<String, Object?>? query]) {
    final q = <String, String>{};
    query?.forEach((k, v) {
      if (v != null && '$v'.isNotEmpty) q[k] = '$v';
    });
    return Uri.parse('${baseUrl()}$path').replace(queryParameters: q.isEmpty ? null : q);
  }

  /// Reads are safe to repeat, so a read that gets no answer is tried once more after [retryDelay]
  /// (a sleeping hosted server usually answers the second time). Writes are never repeated automatically.
  Future<dynamic> get(String path, {Map<String, Object?>? query, bool auth = true}) async {
    try {
      return await _send('GET', path, query: query, auth: auth);
    } on ApiException catch (e) {
      if (!e.isNetwork) rethrow;
      await Future<void>.delayed(retryDelay);
      return _send('GET', path, query: query, auth: auth);
    }
  }

  /// Wakes the server (health check) without waiting for anything else. True when it answered.
  Future<bool> ping({Duration timeout = const Duration(seconds: 70)}) async {
    try {
      final res = await _http.get(uri('/actuator/health')).timeout(timeout);
      return res.statusCode == 200;
    } catch (_) {
      return false;
    }
  }

  Future<dynamic> post(String path, [Object? body, Map<String, String>? headers, bool auth = true]) =>
      _send('POST', path, body: body, headers: headers, auth: auth);

  Future<dynamic> put(String path, [Object? body]) => _send('PUT', path, body: body);

  Future<dynamic> patch(String path, [Object? body]) => _send('PATCH', path, body: body);

  Future<dynamic> delete(String path, [Object? body]) => _send('DELETE', path, body: body);

  Future<dynamic> _send(String method, String path,
      {Map<String, Object?>? query, Object? body, Map<String, String>? headers, bool auth = true, bool retried = false}) async {
    final req = http.Request(method, uri(path, query));
    req.headers['Accept'] = 'application/json';
    req.headers['Accept-Language'] = language;
    if (headers != null) req.headers.addAll(headers);
    if (body != null) {
      req.headers['Content-Type'] = 'application/json';
      req.body = jsonEncode(body);
    }
    if (auth) {
      final t = await tokens.access();
      if (t != null) req.headers['Authorization'] = 'Bearer $t';
    }
    http.Response res;
    try {
      res = await http.Response.fromStream(await _http.send(req).timeout(timeout));
    } on TimeoutException {
      throw ApiException(0, 'TIMEOUT', 'Server did not answer in time');
    } catch (e) {
      throw ApiException(0, 'NETWORK', 'Cannot reach the server');
    }
    if (res.statusCode == 401 && auth && !retried && await tokens.refresh() != null) {
      if (await _tryRefresh()) {
        return _send(method, path, query: query, body: body, headers: headers, auth: auth, retried: true);
      }
    }
    return _decode(res, auth);
  }

  /// Binary download (QR images, documents).
  Future<Uint8List> getBytes(String path) async {
    final req = http.Request('GET', uri(path));
    final t = await tokens.access();
    if (t != null) req.headers['Authorization'] = 'Bearer $t';
    final res = await http.Response.fromStream(await _http.send(req).timeout(timeout));
    if (res.statusCode >= 400) _decode(res, true);
    return res.bodyBytes;
  }

  /// Multipart upload (driver documents).
  Future<dynamic> upload(String path, {required Map<String, String> fields, required String fileField,
      required List<int> bytes, required String filename}) async {
    final req = http.MultipartRequest('POST', uri(path));
    req.fields.addAll(fields);
    req.files.add(http.MultipartFile.fromBytes(fileField, bytes, filename: filename));
    final t = await tokens.access();
    if (t != null) req.headers['Authorization'] = 'Bearer $t';
    try {
      final res = await http.Response.fromStream(await _http.send(req).timeout(const Duration(seconds: 60)));
      return _decode(res, true);
    } on ApiException {
      rethrow;
    } catch (_) {
      throw ApiException(0, 'NETWORK', 'Cannot reach the server');
    }
  }

  Future<bool> _tryRefresh() async {
    _refreshing ??= _doRefresh().whenComplete(() => _refreshing = null);
    await _refreshing;
    return await tokens.access() != null;
  }

  Future<void> _doRefresh() async {
    final r = await tokens.refresh();
    try {
      final res = await _http
          .post(uri('/api/auth/refresh'), headers: {'Content-Type': 'application/json'}, body: jsonEncode({'refreshToken': r}))
          .timeout(timeout);
      if (res.statusCode == 200) {
        final j = jsonDecode(utf8.decode(res.bodyBytes)) as Map<String, dynamic>;
        await tokens.save(j['accessToken'] as String, j['refreshToken'] as String);
        return;
      }
    } catch (_) {}
    await tokens.clear();
    onSessionExpired?.call();
  }

  dynamic _decode(http.Response res, bool auth) {
    final text = utf8.decode(res.bodyBytes);
    dynamic json;
    if (text.isNotEmpty) {
      try {
        json = jsonDecode(text);
      } catch (_) {
        json = text;
      }
    }
    if (res.statusCode >= 200 && res.statusCode < 300) return json;
    if (res.statusCode == 401 && auth) onSessionExpired?.call();
    if (json is Map<String, dynamic>) {
      final det = json['details'];
      throw ApiException(res.statusCode, (json['code'] ?? 'HTTP_${res.statusCode}') as String,
          (json['message'] ?? 'Request failed') as String, det is Map<String, dynamic> ? det : null);
    }
    throw ApiException(res.statusCode, 'HTTP_${res.statusCode}', 'Request failed');
  }

  /// Spring pages come as {content:[...]} (sometimes with a nested "page" object). Lists also accepted.
  static List<Map<String, dynamic>> items(dynamic json) {
    if (json is List) return json.cast<Map<String, dynamic>>();
    if (json is Map && json['content'] is List) return (json['content'] as List).cast<Map<String, dynamic>>();
    return const [];
  }
}
