import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/features/home/ad_sound.dart';
import 'package:ridebokking/features/home/ad_video.dart';
import 'package:ridebokking/features/home/home_banners.dart';

// The real video_player package runs in the sound test; only the phone's own player is replaced
// ignore: depend_on_referenced_packages
import 'package:video_player_platform_interface/video_player_platform_interface.dart';

import 'helpers.dart';

void main() {
  tearDown(() {
    AdVideoLayer.testBuilder = null;
    AdVideoLayer.testFile = null;
    AdSound.instance.reset();
  });

  test('video of an ad: uploaded MP4 or YouTube id; anything else = photo only', () {
    expect(adVideoOf({'videoType': 'FILE', 'videoUrl': '/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4'}),
        ('FILE', '/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4'));
    expect(adVideoOf({'videoType': 'YOUTUBE', 'videoUrl': 'https://www.youtube.com/watch?v=dQw4w9WgXcQ', 'youtubeId': 'dQw4w9WgXcQ'}), ('YOUTUBE', 'dQw4w9WgXcQ'));
    // Switched off by Admin: the server sends no videoType
    expect(adVideoOf({'videoUrl': null, 'videoType': null}), isNull);
    expect(adVideoOf({'videoType': 'FILE', 'videoUrl': 'https://evil.example/x.mp4'}), isNull);
    expect(adVideoOf({'videoType': 'YOUTUBE', 'youtubeId': 'bad'}), isNull);
  });

  test('Offers row: a card plays only while at least half of it is in view', () {
    expect(HomeOffers.cardInView(0, 0, 360), isTrue);
    expect(HomeOffers.cardInView(1, 0, 360), isTrue); // middle at 342
    expect(HomeOffers.cardInView(2, 0, 360), isFalse);
    expect(HomeOffers.cardInView(0, 300, 360), isFalse);
    expect(HomeOffers.cardInView(2, 300, 360), isTrue);
  });

  testWidgets('top banner plays the video only on the banner that is showing; speaker button on it', (tester) async {
    final played = <String>[];
    AdVideoLayer.testBuilder = (type, src) {
      played.add('$type:$src');
      return Container(key: Key('video_$src'), color: Colors.black);
    };
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      if (r.url.path != '/api/public/banners') return null;
      return http.Response(jsonEncode([
        {'id': 5, 'title': 'Video shop', 'imageUrl': 'https://cdn.invalid/s.jpg', 'service': 'ALL', 'videoType': 'YOUTUBE', 'youtubeId': 'dQw4w9WgXcQ',
          'videoUrl': 'https://www.youtube.com/watch?v=dQw4w9WgXcQ'},
        {'id': 6, 'title': 'Second', 'imageUrl': 'https://cdn.invalid/t.jpg', 'service': 'ALL', 'videoType': 'FILE',
          'videoUrl': '/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4'},
        {'id': 7, 'title': 'Photo only', 'imageUrl': 'https://cdn.invalid/u.jpg', 'service': 'ALL'},
      ]), 200, headers: {'content-type': 'application/json; charset=utf-8'});
    }));
    await tester.pumpWidget(wrap(s, const Scaffold(body: HomeBanners())));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('video_dQw4w9WgXcQ')), findsOneWidget);
    expect(find.byKey(const Key('video_/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4')), findsNothing);
    // Playing: the corner is the speaker button
    expect(find.byKey(const Key('ad_sound_banner_5')), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  const file = '/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4';
  Map<String, dynamic> ad(int id) => {'id': id, 'title': 'Ad $id', 'imageUrl': 'https://cdn.invalid/$id.jpg', 'service': 'ALL', 'linkUrl': '/bus',
    'videoType': 'FILE', 'videoUrl': file.replaceFirst('0', '$id')};

  /// Home with the top banner and the Offers row; returns the ids of the ads whose link was opened.
  Future<List<String>> pumpHome(WidgetTester tester, List<Map<String, dynamic>> ads, {double gap = 0}) async {
    final opened = <String>[];
    final s = await makeState(prefs: {'language': 'en'}, client: fakeServer((r) async {
      final m = RegExp(r'/api/public/banners/(\d+)/click').firstMatch(r.url.path);
      if (m != null) opened.add(m.group(1)!);
      return m == null ? null : http.Response('{}', 200);
    }));
    final list = Future.value(ads);
    await tester.pumpWidget(wrap(s, Scaffold(body: ListView(children: [HomeBanners(ads: list), HomeOffers(ads: list), SizedBox(height: gap)]))));
    await tester.pumpAndSettle();
    return opened;
  }

  testWidgets('speaker turns the real player volume on and off, one ad at a time, and never opens the ad', (tester) async {
    final phone = FakePlayer();
    // The package closes a player in real time, not in the test's own clock
    Future<void> letPlayersClose() async {
      await tester.runAsync(() => Future<void>.delayed(const Duration(milliseconds: 20)));
      await tester.pump();
    }

    VideoPlayerPlatform.instance = phone;
    AdVideoLayer.testFile = (url) async => File('/tmp/${Uri.parse(url).pathSegments.last}');
    final opened = await pumpHome(tester, [ad(1), ad(2)], gap: 2000);
    final banner = find.byKey(const Key('ad_sound_banner_1'));
    final offer = find.byKey(const Key('ad_sound_offers_2'));
    expect(phone.loud, isEmpty); // everything starts silent
    expect(phone.playing, isNotEmpty);

    await tester.tap(banner);
    await tester.pumpAndSettle();
    expect(phone.loud, hasLength(1));
    final first = phone.loud.single;
    expect(find.descendant(of: banner, matching: find.byIcon(Icons.volume_up_rounded)), findsOneWidget);

    await tester.tap(offer);
    await tester.pumpAndSettle();
    expect(phone.loud, hasLength(1)); // the other ad went silent
    expect(phone.loud.single, isNot(first));

    await tester.tap(offer);
    await tester.pumpAndSettle();
    expect(phone.loud, isEmpty);
    expect(opened, isEmpty); // no speaker tap opened a link

    // Scrolled off the screen: silent; back on the screen: the choice is remembered
    await tester.tap(banner);
    await tester.pumpAndSettle();
    expect(phone.loud, [first]);
    final page = tester.state<ScrollableState>(find.byType(Scrollable).first).position;
    page.jumpTo(230);
    await tester.pump();
    await tester.pump();
    expect(phone.loud, isEmpty);
    page.jumpTo(0);
    await tester.pumpAndSettle();
    expect(phone.loud, hasLength(1));

    // Next slide keeps the sound
    await tester.drag(find.byKey(const Key('home_banners')), const Offset(-700, 0));
    await tester.pumpAndSettle();
    expect(find.descendant(of: find.byKey(const Key('ad_sound_banner_2')), matching: find.byIcon(Icons.volume_up_rounded)), findsOneWidget);
    await letPlayersClose();
    expect(phone.loud, hasLength(1));
    expect(opened, isEmpty);

    // A tap anywhere else still opens the ad
    await tester.tapAt(tester.getCenter(find.byKey(const Key('home_banners'))));
    await tester.pump();
    expect(opened, ['2']);
    await tester.pumpWidget(const SizedBox());
    await letPlayersClose();
    expect(phone.playing, isEmpty);
  });

  testWidgets('another bottom tab or page in front: no sound', (tester) async {
    AdVideoLayer.testBuilder = (type, src) => const SizedBox.expand();
    const spot = (place: 'banner', id: 1);
    final s = await makeState(prefs: {'language': 'en'});
    final list = Future.value([ad(1)]);
    Widget tabs(int i) => wrap(s, Scaffold(body: IndexedStack(index: i, children: [ListView(children: [HomeBanners(ads: list)]), const Text('Trips')])));
    await tester.pumpWidget(tabs(0));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('ad_sound_banner_1')));
    await tester.pumpAndSettle();
    expect(AdSound.instance.isHeard(spot), isTrue);
    await tester.pumpWidget(tabs(1));
    await tester.pumpAndSettle();
    expect(AdSound.instance.isHeard(spot), isFalse);
    await tester.pumpWidget(tabs(0));
    await tester.pumpAndSettle();
    expect(AdSound.instance.isHeard(spot), isTrue);
    await tester.pumpWidget(const SizedBox());
  });
}

/// The phone's video player: remembers which players are playing and their volume.
class FakePlayer extends VideoPlayerPlatform {
  int _next = 0;
  final volume = <int, double>{};
  final playing = <int>{};
  List<int> get loud => [for (final e in volume.entries) if (e.value > 0 && playing.contains(e.key)) e.key];

  @override
  Future<void> init() async {}
  @override
  Future<void> setMixWithOthers(bool mixWithOthers) async {}
  @override
  Future<int?> createWithOptions(VideoCreationOptions options) async {
    volume[++_next] = 1;
    return _next;
  }

  @override
  Stream<VideoEvent> videoEventsFor(int playerId) =>
      Stream.value(VideoEvent(eventType: VideoEventType.initialized, duration: const Duration(seconds: 13), size: const Size(1280, 720)));
  @override
  Future<void> setVolume(int playerId, double v) async => volume[playerId] = v;
  @override
  Future<void> setLooping(int playerId, bool looping) async {}
  @override
  Future<void> setPlaybackSpeed(int playerId, double speed) async {}
  @override
  Future<void> play(int playerId) async => playing.add(playerId);
  @override
  Future<void> pause(int playerId) async => playing.remove(playerId);
  @override
  Future<void> dispose(int playerId) async {
    playing.remove(playerId);
    volume.remove(playerId);
  }

  @override
  Future<Duration> getPosition(int playerId) async => Duration.zero;
  @override
  Widget buildViewWithOptions(VideoViewOptions options) => const SizedBox.expand();
}
