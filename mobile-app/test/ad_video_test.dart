import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';
import 'package:ridebokking/features/home/ad_video.dart';
import 'package:ridebokking/features/home/home_banners.dart';

import 'helpers.dart';

void main() {
  tearDown(() => AdVideoLayer.testBuilder = null);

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

  testWidgets('top banner plays the video only on the banner that is showing; ▶ mark on video ads', (tester) async {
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
    expect(find.byType(AdVideoBadge), findsWidgets);
    await tester.pumpWidget(const SizedBox());
  });
}
