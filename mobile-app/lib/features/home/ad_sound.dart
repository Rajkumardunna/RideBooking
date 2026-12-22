import 'package:material_ui/material_ui.dart';

import '../../core/l10n.dart';
import 'ad_video.dart';

/// Where a video ad is shown and which ad it is. The same ad can be in the top banner and in "Offers near you".
typedef AdSpot = ({String place, int id});

/// Sound of video ads. Every ad starts silent; the customer turns sound on with the speaker button and the choice is
/// remembered until the app is closed. Only ONE ad is heard at a time: the one whose speaker was tapped or, once it
/// is no longer showing, the ad now playing in the same place (the next slide of the top banner).
class AdSound extends ChangeNotifier {
  AdSound._();
  static final instance = AdSound._();

  AdSpot? _chosen; // null = sound off
  final List<AdSpot> _playing = [];

  bool isPlaying(AdSpot s) => _playing.contains(s);

  bool isHeard(AdSpot s) {
    final c = _chosen;
    if (c == null || !_playing.contains(s)) return false;
    if (_playing.contains(c)) return s == c;
    return _playing.firstWhere((p) => p.place == c.place, orElse: () => c) == s;
  }

  /// The ad's video came on screen (true) or left it (false).
  void setPlaying(AdSpot s, bool on) {
    if (on == _playing.contains(s)) return;
    on ? _playing.add(s) : _playing.remove(s);
    notifyListeners();
  }

  /// Speaker button.
  void toggle(AdSpot s) {
    _chosen = isHeard(s) ? null : s;
    notifyListeners();
  }

  @visibleForTesting
  void reset() {
    _chosen = null;
    _playing.clear();
    notifyListeners();
  }
}

/// Corner of a video ad: a speaker button while the video plays (turns the sound on or off and never opens the ad's
/// link), otherwise the small ▶ mark.
class AdSoundButton extends StatelessWidget {
  const AdSoundButton({super.key, required this.spot});
  final AdSpot spot;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
    listenable: AdSound.instance,
    builder: (context, _) {
      if (!AdSound.instance.isPlaying(spot)) return const Padding(padding: EdgeInsets.all(6), child: AdVideoBadge());
      final heard = AdSound.instance.isHeard(spot);
      return IconButton(
        key: Key('ad_sound_${spot.place}_${spot.id}'),
        tooltip: context.tr(heard ? 'ad_sound_off' : 'ad_sound_on'),
        onPressed: () => AdSound.instance.toggle(spot),
        style: IconButton.styleFrom(backgroundColor: Colors.black54, foregroundColor: Colors.white, minimumSize: const Size(36, 36), padding: EdgeInsets.zero),
        icon: Icon(heard ? Icons.volume_up_rounded : Icons.volume_off_rounded, size: 20),
      );
    },
  );
}
