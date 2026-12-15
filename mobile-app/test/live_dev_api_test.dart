// Live check of the app's own network code against a real server. Skipped unless the address is given:
//   flutter test test/live_dev_api_test.dart --dart-define=RB_LIVE_API=https://<dev api host>
// Read-only: it never signs in, books or pays. Plain `test()` (no widget binding), so real HTTP is used.
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:ridebokking/core/api_client.dart';
import 'package:ridebokking/core/app_state.dart';
import 'package:ridebokking/core/prefs.dart';
import 'package:ridebokking/core/token_store.dart';
import 'package:shared_preferences/shared_preferences.dart';

const live = String.fromEnvironment('RB_LIVE_API');

void main() {
  final skip = live.isEmpty ? 'set --dart-define=RB_LIVE_API=https://... to run' : null;
  final api = ApiClient(baseUrl: () => live, tokens: MemoryTokenStore(), client: http.Client());
  final tomorrow = DateTime.now().add(const Duration(days: 1)).toIso8601String().substring(0, 10);

  test('server wakes and answers the health check', () async {
    final sw = Stopwatch()..start();
    expect(await api.ping(), isTrue);
    printOnFailure('health in ${sw.elapsedMilliseconds} ms');
  }, skip: skip, timeout: const Timeout(Duration(seconds: 90)));

  test('guest calls used by Home, BookTheBus, FriendlyRide and LocalRide', () async {
    final cfg = await api.get('/api/public/app-config', auth: false) as Map<String, dynamic>;
    expect(cfg['appName'], 'RideBooking');
    final cities = await api.get('/api/public/cities') as List;
    expect(cities, isNotEmpty);
    final from = (cities.first as Map)['id'];
    final to = (cities.length > 1 ? cities[1] as Map : cities.first as Map)['id'];
    expect(await api.get('/api/public/bus/popular-routes', auth: false), isA<List>());
    expect(await api.get('/api/public/bus/offers', auth: false), isA<List>());
    expect(await api.post('/api/public/bus/search', {'fromCityId': from, 'toCityId': to, 'date': tomorrow, 'passengers': 1, 'sort': 'EARLIEST'}),
        isA<List>());
    expect(await api.get('/api/public/friendlyride/search', query: {'fromCityId': from, 'toCityId': to, 'date': tomorrow, 'seats': 1}),
        isA<List>());
    expect(await api.get('/api/public/places/search', query: {'q': 'Ameerpet'}), isA<List>());
    try {
      final est = await api.post('/api/public/localride/estimate', {'pickupLat': 17.385, 'pickupLng': 78.4867, 'dropLat': 17.44, 'dropLng': 78.35});
      expect(est, isA<Map>());
    } on ApiException catch (e) {
      // A clear business answer (for example no fares set up for the city) is fine; a network or server error is not.
      expect(e.isNetwork, isFalse);
      expect(e.status, lessThan(500), reason: '${e.code} ${e.message}');
    }
  }, skip: skip, timeout: const Timeout(Duration(seconds: 120)));

  test('app start-up against the live server finishes within the start-up limit', () async {
    SharedPreferences.setMockInitialValues({'serverUrl': live, 'language': 'en'});
    final prefs = Prefs(await SharedPreferences.getInstance());
    final s = AppState(prefs: prefs, tokens: MemoryTokenStore(),
        api: ApiClient(baseUrl: () => live, tokens: MemoryTokenStore(), client: http.Client()));
    final sw = Stopwatch()..start();
    await s.init();
    expect(s.ready, isTrue);
    expect(sw.elapsed, lessThan(AppState.optionalStartupWait + const Duration(seconds: 1)));
    expect(s.config.environment, 'DEV');
  }, skip: skip, timeout: const Timeout(Duration(seconds: 60)));

  test('unreachable address: a clear network error, quickly', () async {
    final bad = ApiClient(baseUrl: () => 'https://no-such-host.invalid', tokens: MemoryTokenStore(), client: http.Client(),
        retryDelay: Duration.zero);
    final sw = Stopwatch()..start();
    await expectLater(bad.get('/api/public/cities'), throwsA(isA<ApiException>().having((e) => e.isNetwork, 'isNetwork', isTrue)));
    expect(sw.elapsed, lessThan(const Duration(seconds: 30)));
  }, skip: skip);
}
