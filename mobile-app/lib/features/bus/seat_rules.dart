import '../../core/models.dart';

/// One seat from GET /api/bus/trips/{id}/seats.
class BusSeat {
  BusSeat({
    required this.number,
    required this.deck,
    required this.row,
    required this.col,
    required this.type,
    required this.position,
    required this.ladiesOnly,
    required this.status,
    required this.lockedByMe,
    required this.price,
    this.bookedGender,
  });

  final String number;
  final String deck;
  final int row;
  final int col;
  final String type;
  final String? position;
  final bool ladiesOnly;
  final String status;
  final bool lockedByMe;
  final double price;
  final String? bookedGender;

  factory BusSeat.fromJson(Map<String, dynamic> j) => BusSeat(
        number: '${j['seatNumber']}',
        deck: '${j['deck'] ?? 'LOWER'}',
        row: toInt(j['row']),
        col: toInt(j['col']),
        type: '${j['seatType'] ?? 'SEATER'}',
        position: str(j['position']),
        ladiesOnly: j['ladiesOnly'] == true,
        status: '${j['status'] ?? 'AVAILABLE'}',
        lockedByMe: j['lockedByMe'] == true,
        price: toDouble(j['price']),
        bookedGender: str(j['bookedGender']),
      );

  /// A seat can be chosen if it is free, or already held by this user.
  bool get selectable => status == 'AVAILABLE' || (status == 'LOCKED' && lockedByMe);
}

enum SeatPick { added, removed, notAvailable, limitReached }

/// Seat selection rules used by the seat map (the server checks them again).
class SeatRules {
  SeatRules({this.maxSeats = 6});
  final int maxSeats;

  SeatPick toggle(Set<String> selected, BusSeat seat) {
    if (selected.contains(seat.number)) {
      selected.remove(seat.number);
      return SeatPick.removed;
    }
    if (!seat.selectable) return SeatPick.notAvailable;
    if (selected.length >= maxSeats) return SeatPick.limitReached;
    selected.add(seat.number);
    return SeatPick.added;
  }

  /// Sum of seat prices shown before the server quote.
  static double total(Iterable<BusSeat> seats, Set<String> selected) =>
      seats.where((s) => selected.contains(s.number)).fold(0.0, (a, s) => a + s.price);

  /// A ladies-only seat needs a female passenger. Returns the seat numbers that break the rule.
  static List<String> ladiesViolations(Map<String, String?> genderBySeat, Map<String, bool> ladiesBySeat) => [
        for (final e in genderBySeat.entries)
          if ((ladiesBySeat[e.key] ?? false) && e.value != 'FEMALE') e.key,
      ];
}
