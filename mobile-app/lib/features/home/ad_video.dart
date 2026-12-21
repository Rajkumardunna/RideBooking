import 'dart:async';
import 'dart:io';

import 'package:flutter_cache_manager/flutter_cache_manager.dart';
import 'package:material_ui/material_ui.dart';
import 'package:video_player/video_player.dart';
import 'package:youtube_player_iframe/youtube_player_iframe.dart';

/// Video of an ad from GET /api/public/banners: videoType FILE (uploaded MP4, videoUrl) or YOUTUBE (youtubeId).
/// Returns ('FILE', url) / ('YOUTUBE', id), or null when the ad has no video (or videos are switched off by Admin).
(String, String)? adVideoOf(Map<String, dynamic> b) {
  final type = b['videoType'];
  final url = '${b['videoUrl'] ?? ''}'.trim();
  final yt = '${b['youtubeId'] ?? ''}'.trim();
  if (type == 'YOUTUBE' && RegExp(r'^[A-Za-z0-9_-]{11}$').hasMatch(yt)) return ('YOUTUBE', yt);
  if (type == 'FILE' && RegExp(r'^/api/public/ad-videos/[a-f0-9]{32}\.mp4$').hasMatch(url)) return ('FILE', url);
  return null;
}

/// Saves uploaded ad videos on the phone, so each video is downloaded only once (saves the customer's data and the
/// server's monthly data). Kept 30 days, at most 30 videos.
final adVideoCache = CacheManager(Config('rb_ad_videos', stalePeriod: const Duration(days: 30), maxNrOfCacheObjects: 30));

/// The muted, looping video on top of an ad photo. Only built while the ad is on screen ([active]); the photo under it
/// shows until the video is ready and stays when it cannot play. Taps go to the ad itself (the video ignores them).
class AdVideoLayer extends StatelessWidget {
  const AdVideoLayer({super.key, required this.ad, required this.server, required this.active});
  final Map<String, dynamic> ad;
  final String server;
  final bool active;

  /// Tests replace the players (no video plugin in widget tests).
  @visibleForTesting
  static Widget Function(String type, String src)? testBuilder;

  @override
  Widget build(BuildContext context) {
    final v = adVideoOf(ad);
    // Not on screen, or the screen is covered by another page: no player at all
    if (v == null || !active || !TickerMode.valuesOf(context).enabled) return const SizedBox.shrink();
    final builder = testBuilder;
    if (builder != null) return IgnorePointer(child: builder(v.$1, v.$2));
    return IgnorePointer(
      child: v.$1 == 'FILE' ? _FileVideo(key: ValueKey(v.$2), url: _abs(v.$2, server)) : _YouTubeVideo(key: ValueKey(v.$2), id: v.$2),
    );
  }

  static String _abs(String path, String server) {
    final base = server.endsWith('/') ? server.substring(0, server.length - 1) : server;
    return path.startsWith('/') ? '$base$path' : path;
  }
}

/// Small ▶ mark on ads that have a video.
class AdVideoBadge extends StatelessWidget {
  const AdVideoBadge({super.key});
  @override
  Widget build(BuildContext context) => Container(
    width: 24,
    height: 24,
    decoration: const BoxDecoration(color: Colors.black54, shape: BoxShape.circle),
    child: const Icon(Icons.play_arrow_rounded, color: Colors.white, size: 16),
  );
}

class _FileVideo extends StatefulWidget {
  const _FileVideo({super.key, required this.url});
  final String url;
  @override
  State<_FileVideo> createState() => _FileVideoState();
}

class _FileVideoState extends State<_FileVideo> {
  VideoPlayerController? _c;
  bool _ready = false;

  @override
  void initState() {
    super.initState();
    unawaited(_start());
  }

  Future<void> _start() async {
    try {
      final File file = await adVideoCache.getSingleFile(widget.url);
      if (!mounted) return;
      final c = VideoPlayerController.file(file, videoPlayerOptions: VideoPlayerOptions(mixWithOthers: true));
      _c = c;
      await c.initialize();
      await c.setVolume(0);
      await c.setLooping(true);
      if (!mounted) return;
      await c.play();
      setState(() => _ready = true);
    } catch (_) {
      // No video (offline, server switched it off, bad file): the photo stays
    }
  }

  @override
  void dispose() {
    _c?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final c = _c;
    if (!_ready || c == null) return const SizedBox.shrink();
    return FittedBox(
      fit: BoxFit.cover,
      clipBehavior: Clip.hardEdge,
      child: SizedBox(width: c.value.size.width, height: c.value.size.height, child: VideoPlayer(c)),
    );
  }
}

class _YouTubeVideo extends StatefulWidget {
  const _YouTubeVideo({super.key, required this.id});
  final String id;
  @override
  State<_YouTubeVideo> createState() => _YouTubeVideoState();
}

class _YouTubeVideoState extends State<_YouTubeVideo> {
  late final YoutubePlayerController _c = YoutubePlayerController.fromVideoId(
    videoId: widget.id,
    autoPlay: true,
    params: const YoutubePlayerParams(
      mute: true,
      loop: true,
      showControls: false,
      showFullscreenButton: false,
      enableKeyboard: false,
      showVideoAnnotations: false,
      strictRelatedVideos: true,
      playsInline: true,
      enableCaption: false,
    ),
  );

  @override
  void dispose() {
    unawaited(_c.close());
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (context, box) => ClipRect(
      child: OverflowBox(
        maxWidth: double.infinity,
        maxHeight: double.infinity,
        // Fill the ad box like "cover": a 16:9 video wider or taller than the box is cut at the sides
        child: SizedBox(
          width: box.maxWidth / box.maxHeight > 16 / 9 ? box.maxWidth : box.maxHeight * 16 / 9,
          height: box.maxWidth / box.maxHeight > 16 / 9 ? box.maxWidth * 9 / 16 : box.maxHeight,
          child: YoutubePlayer(controller: _c, aspectRatio: 16 / 9, enableFullScreenOnVerticalDrag: false, autoFullScreen: false),
        ),
      ),
    ),
  );
}
