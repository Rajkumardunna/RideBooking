package com.ridebokking.bus.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class BirthdayOfferTest {
    @Test
    void leapDayBirthdayIsOn28FebruaryInOtherYears() {
        LocalDate leap = LocalDate.of(2000, 2, 29);
        assertThat(BirthdayOffer.isBirthday(leap, LocalDate.of(2028, 2, 29))).isTrue();
        assertThat(BirthdayOffer.isBirthday(leap, LocalDate.of(2028, 2, 28))).isFalse();
        assertThat(BirthdayOffer.isBirthday(leap, LocalDate.of(2027, 2, 28))).isTrue();
        assertThat(BirthdayOffer.isBirthday(LocalDate.of(1990, 12, 22), LocalDate.of(2026, 12, 22))).isTrue();
        assertThat(BirthdayOffer.isBirthday(LocalDate.of(1990, 12, 22), LocalDate.of(2026, 12, 23))).isFalse();
    }
}
