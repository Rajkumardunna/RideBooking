package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.TripSeat;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Seat neighbour rule: a passenger is never seated right next to a stranger of the other gender. People booked in
 * the same booking may sit together in any mix; the rule only looks at seats already booked by other bookings.
 * Two seats are next to each other when they are on the same deck, in the same row and in side-by-side columns
 * (the walkway column has no seats, so seats across the walkway are never neighbours). Super Admin can switch the
 * rule off with the setting {@value #SETTING}.
 */
public final class SeatGenderRule {
    public static final String SETTING = "bus.seat_gender_rule";
    /** Neighbours of both genders are booked: the seat cannot be given to a single traveller. */
    public static final String NONE = "NONE";

    private SeatGenderRule() {}

    static boolean nextTo(TripSeat a, TripSeat b) {
        return a != b && a.getDeck().equals(b.getDeck()) && a.getRowNo() == b.getRowNo() && Math.abs(a.getColNo() - b.getColNo()) == 1;
    }

    /**
     * For a free seat: "FEMALE" or "MALE" when a booked neighbour is a woman or a man, {@link #NONE} when both, null when
     * anyone may take it. {@code genderOfBookedSeat} gives the gender on a booked seat (by trip seat id), or null.
     */
    public static String requiredGender(TripSeat seat, List<TripSeat> all, Function<Long, String> genderOfBookedSeat) {
        Set<String> found = new HashSet<>();
        for (TripSeat o : all) {
            if (!nextTo(seat, o) || !TripSeat.BOOKED.equals(o.getStatus())) continue;
            String g = genderOfBookedSeat.apply(o.getId());
            if ("FEMALE".equals(g) || "MALE".equals(g)) found.add(g);
        }
        if (found.isEmpty()) return null;
        return found.size() > 1 ? NONE : found.iterator().next();
    }

    /** Message when a passenger of {@code gender} may not take the seat, or null when allowed. */
    public static String problem(String seatNumber, String required, String gender) {
        if (required == null) return null;
        if (NONE.equals(required)) return "Seat " + seatNumber + " is between a man and a woman from other bookings. Please choose another seat.";
        if (required.equals(gender)) return null;
        return "Seat " + seatNumber + " is next to a " + ("FEMALE".equals(required) ? "woman" : "man")
                + " from another booking, so only a " + ("FEMALE".equals(required) ? "woman" : "man") + " can take it. Please choose another seat.";
    }
}
