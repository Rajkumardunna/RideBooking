import 'dart:async';
import 'dart:io';

import 'package:flutter_cache_manager/flutter_cache_manager.dart';
import 'package:material_ui/material_ui.dart';
import 'package:video_player/video_player.dart';
import 'package:youtube_player_iframe/youtube_player_iframe.dart';

import 'ad_sound.dart';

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

/// The looping video on top of an ad photo. Only built while the ad is on screen ([active]); the photo under it shows
/// until the video is ready and stays when it cannot play. Taps go to the ad itself (the video ignores them).
/// It is silent unless the customer turned this ad's sound on with its [AdSoundButton] (see [AdSound]).
class AdVideoLayer extends StatefulWidget {
  const AdVideoLayer({super.key, required this.ad, required this.server, required this.active, required this.place});
  final Map<String, dynamic> ad;
  final String server;
  final bool active;

  /// 'banner' (top banner) or 'offers' (Offers near you).
  final String place;

  /// Tests replace the players (no video plugin in widget tests).
  @visibleForTesting
  static Widget Function(String type, String src)? testBuilder;

  /// Tests replace the download of an uploaded video.
  @visibleForTesting
  static Future<File> Function(String url)? testFile;

  static AdSpot spotOf(Map<String, dynamic> ad, String place) => (place: place, id: (ad['id'] as num?)?.toInt() ?? 0);

  static String _abs(String path, String server) {
    final base = server.endsWith('/') ? server.substring(0, server.length - 1) : server;
    return path.startsWith('/') ? '$base$path' : path;
  }

  @override
  State<AdVideoLayer> createState() => _AdVideoLayerState();
}

class _AdVideoLayerState extends State<AdVideoLayer> {
  ScrollPosition? _page; // the home screen's own up/down scroll
  AdSpot? _reported;
  bool _showing = false;
  bool _waiting = false;
  bool _ready = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final p = Scrollable.maybeOf(context, axis: Axis.vertical)?.position;
    if (p == _page) return;
    _page?.removeListener(_afterFrame);
    _page = p?..addListener(_afterFrame);
  }

  @override
  void dispose() {
    _page?.removeListener(_afterFrame);
    final s = _reported;
    // Not during the frame that removes this widget: the speaker button may still have to rebuild
    if (s != null) scheduleMicrotask(() => AdSound.instance.setPlaying(s, false));
    super.dispose();
  }

  /// At least half of the ad is between the top and bottom of the screen.
  bool _inView() {
    final box = context.findRenderObject();
    if (box is! RenderBox || !box.attached || !box.hasSize) return false;
    final middle = box.localToGlobal(box.size.center(Offset.zero)).dy;
    return middle >= 0 && middle <= MediaQuery.sizeOf(context).height;
  }

  /// Checks after the frame, when the new scroll position has been laid out.
  void _afterFrame() {
    if (_waiting) return;
    _waiting = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _waiting = false;
      _report();
    });
  }

  /// Tells [AdSound] whether this ad can be heard now, so an ad scrolled off the screen goes silent.
  void _report() {
    if (!mounted) return;
    final s = AdVideoLayer.spotOf(widget.ad, widget.place);
    final old = _reported;
    if (old != null && old != s) AdSound.instance.setPlaying(old, false);
    _reported = s;
    AdSound.instance.setPlaying(s, _showing && _ready && _inView());
  }

  void _onReady() {
    if (!mounted) return;
    _ready = true;
    _report();
  }

  @override
  Widget build(BuildContext context) {
    final v = adVideoOf(widget.ad);
    // Not on screen, or the screen is covered by another page or another tab is open: no player at all
    _showing = v != null && widget.active && TickerMode.valuesOf(context).enabled && Visibility.of(context);
    if (!_showing) _ready = false;
    _afterFrame();
    if (v == null || !_showing) return const SizedBox.shrink();
    final builder = AdVideoLayer.testBuilder;
    if (builder != null) {
      _ready = true;
      return IgnorePointer(child: builder(v.$1, v.$2));
    }
    final spot = AdVideoLayer.spotOf(widget.ad, widget.place);
    return IgnorePointer(
      child: v.$1 == 'FILE'
          ? _FileVideo(key: ValueKey(v.$2), url: AdVideoLayer._abs(v.$2, widget.server), spot: spot, onReady: _onReady)
          : _YouTubeVideo(key: ValueKey(v.$2), id: v.$2, spot: spot, onReady: _onReady),
    );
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
  const _FileVideo({super.key, required this.url, required this.spot, required this.onReady});
  final String url;
  final AdSpot spot;
  final VoidCallback onReady;
  @override
  State<_FileVideo> createState() => _FileVideoState();
}

class _FileVideoState extends State<_FileVideo> {
  VideoPlayerController? _c;
  bool _ready = false;

  @override
  void initState() {
    super.initState();
    AdSound.instance.addListener(_sound);
    unawaited(_start());
  }

  void _sound() {
    if (_ready) unawaited(_c?.setVolume(AdSound.instance.isHeard(widget.spot) ? 1 : 0));
  }

  Future<void> _start() async {
    try {
      final File file = await (AdVideoLayer.testFile ?? adVideoCache.getSingleFile)(widget.url);
      if (!mounted) return;
      final c = VideoPlayerController.file(file, videoPlayerOptions: VideoPlayerOptions(mixWithOthers: true));
      _c = c;
      await c.initialize();
      await c.setVolume(0);
      await c.setLooping(true);
      if (!mounted) return;
      await c.play();
      if (!mounted) return;
      setState(() => _ready = true);
      widget.onReady();
      _sound();
    } catch (_) {
      // No video (offline, server switched it off, bad file): the photo stays
    }
  }

  @override
  void dispose() {
    AdSound.instance.removeListener(_sound);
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
  const _YouTubeVideo({super.key, required this.id, required this.spot, required this.onReady});
  final String id;
  final AdSpot spot;
  final VoidCallback onReady;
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

  StreamSubscription<YoutubePlayerValue>? _sub;
  AppLifecycleListener? _life;
  bool _ready = false;
  bool _heard = false;

  @override
  void initState() {
    super.initState();
    AdSound.instance.addListener(_sound);
    _sub = _c.stream.listen((v) {
      if (_ready || v.playerState != PlayerState.playing) return;
      _ready = true;
      widget.onReady();
      _sound();
    });
    // The web player does not stop by itself when the app goes behind (e.g. the ad's own link was opened)
    _life = AppLifecycleListener(onHide: () => _tell(_c.pauseVideo), onShow: () => _tell(_c.playVideo));
  }

  void _tell(Future<void> Function() command) {
    // No answer from the player (closed, offline): nothing to do, the photo or the silent video stays
    if (_ready) unawaited(command().catchError((Object _) {}));
  }

  void _sound() {
    final heard = AdSound.instance.isHeard(widget.spot);
    if (!_ready || heard == _heard) return;
    _heard = heard;
    _tell(heard ? _c.unMute : _c.mute);
    if (heard) _tell(() => _c.setVolume(100));
  }

  @override
  void dispose() {
    AdSound.instance.removeListener(_sound);
    unawaited(_sub?.cancel());
    _life?.dispose();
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
