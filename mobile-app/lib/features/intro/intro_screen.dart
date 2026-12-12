import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../../core/l10n.dart';
import '../../ui/theme.dart';

/// EverlastingLove: a short scrolling intro shown at most once per day.
/// It is a greeting only; the app's name is always RideBokking.
class IntroScreen extends StatefulWidget {
  const IntroScreen({super.key, required this.onDone});
  final VoidCallback onDone;

  @override
  State<IntroScreen> createState() => _IntroScreenState();
}

class _IntroScreenState extends State<IntroScreen> with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(vsync: this, duration: const Duration(seconds: 7));
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    final reduce = WidgetsBinding.instance.platformDispatcher.accessibilityFeatures.disableAnimations;
    if (reduce) {
      _c.value = 1;
    } else {
      _c.forward();
    }
    _timer = Timer(const Duration(seconds: 8), widget.onDone);
  }

  @override
  void dispose() {
    _timer?.cancel();
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final lines = [
      context.tr('intro_line1'),
      context.tr('intro_line2'),
      context.tr('intro_line3'),
    ];
    return Scaffold(
      backgroundColor: RbColors.ink,
      body: SafeArea(
        child: Stack(children: [
          AnimatedBuilder(
            animation: _c,
            builder: (context, _) {
              final h = MediaQuery.sizeOf(context).height;
              final offset = h * (1 - Curves.easeOut.transform(_c.value)) * 0.6;
              return Transform.translate(
                offset: Offset(0, offset),
                child: Opacity(
                  opacity: (_c.value * 2).clamp(0, 1),
                  child: Center(
                    child: Padding(
                      padding: const EdgeInsets.all(RbSpace.xl),
                      child: Column(mainAxisSize: MainAxisSize.min, children: [
                        const Icon(Icons.favorite_rounded, color: Color(0xFFF7C9D7), size: 44),
                        const SizedBox(height: 16),
                        Text('EverlastingLove',
                            style: Theme.of(context).textTheme.headlineMedium?.copyWith(color: Colors.white)),
                        const SizedBox(height: 20),
                        for (final l in lines)
                          Padding(
                            padding: const EdgeInsets.symmetric(vertical: 6),
                            child: Text(l,
                                textAlign: TextAlign.center,
                                style: const TextStyle(color: Color(0xFFD8DEE8), fontSize: 17, height: 1.4)),
                          ),
                      ]),
                    ),
                  ),
                ),
              );
            },
          ),
          Positioned(
            right: 12,
            top: 8,
            child: TextButton(
              onPressed: widget.onDone,
              child: Text(context.tr('skip'), style: const TextStyle(color: Colors.white)),
            ),
          ),
        ]),
      ),
    );
  }
}
