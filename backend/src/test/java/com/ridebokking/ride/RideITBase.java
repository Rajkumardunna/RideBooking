package com.ridebokking.ride;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.driver.DriverProfile;
import com.ridebokking.driver.DriverRepositories.*;
import com.ridebokking.driver.DriverSubscription;
import com.ridebokking.driver.Vehicle;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Helpers for ride tests. Every test makes its own customers and drivers, placed in its own
 * part of Hyderabad, so tests never pick up each other's drivers (or the seeded test drivers
 * that stand near the city centre 17.40, 78.47).
 */
public abstract class RideITBase extends IntegrationTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger(1);
    private static final AtomicInteger REG = new AtomicInteger(1000);

    @Autowired protected UserRepository users;
    @Autowired protected PasswordEncoder encoder;
    @Autowired protected CityRepository cities;
    @Autowired protected DriverProfileRepository profiles;
    @Autowired protected VehicleRepository vehicles;
    @Autowired protected DriverSubscriptionRepository subs;
    @Autowired protected LedgerRepository ledger;

    protected record Person(Long id, String phone) {}
    protected record TestDriver(Long id, String phone, Long vehicleId) {}

    protected City city(String code) { return cities.findByCodeIgnoreCase(code).orElseThrow(); }

    protected Person newUser(String name) {
        String phone = "97" + String.format("%08d", SEQ.getAndIncrement() + (int) (ProcessHandle.current().pid() % 1000) * 10000);
        User u = new User();
        u.setPhone(phone);
        u.setFullName(name);
        u.setGender("MALE");
        u.setDateOfBirth(LocalDate.of(1992, 3, 10));
        u.setPasswordHash(encoder.encode(TestAccounts.PASSWORD));
        u.setPhoneVerified(true);
        u.setTestAccount(true);
        users.save(u);
        return new Person(u.getId(), phone);
    }

    protected String regNo() { return "TS10RT" + REG.getAndIncrement(); }

    /**
     * An approved driver, online at (lat, lng) with an approved vehicle.
     * approvedVehicle=false or subscribed=false or online=false make the driver NOT eligible.
     */
    protected TestDriver newDriver(String type, String cityCode, double lat, double lng, boolean online,
                                   boolean subscribed, boolean approvedVehicle) {
        Person p = newUser("IT Driver " + type);
        User u = users.findById(p.id()).orElseThrow();
        u.getRoles().add(Role.DRIVER);
        users.save(u);
        Vehicle v = new Vehicle();
        v.setOwnerUserId(p.id());
        v.setVehicleType(type);
        v.setRegistrationNumber(regNo());
        v.setModel("Test");
        v.setColor("Blue");
        v.setSeats(switch (type) { case "BIKE" -> 1; case "AUTO" -> 3; default -> 4; });
        v.setStatus(approvedVehicle ? "APPROVED" : "PENDING");
        vehicles.save(v);
        DriverProfile d = new DriverProfile();
        d.setUserId(p.id());
        d.setCityId(city(cityCode).getId());
        d.setStatus(DriverProfile.APPROVED);
        d.setApprovedAt(Instant.now());
        d.setActiveVehicleId(v.getId());
        d.setOnline(online);
        d.setCurrentLat(lat);
        d.setCurrentLng(lng);
        d.setLocationUpdatedAt(Instant.now());
        d.setTrialUsed(true);
        profiles.save(d);
        if (subscribed) {
            DriverSubscription s = new DriverSubscription();
            s.setDriverUserId(p.id());
            s.setKind("CUSTOM");
            s.setStatus("ACTIVE");
            s.setStartAt(Instant.now().minus(Duration.ofDays(1)));
            s.setEndAt(Instant.now().plus(Duration.ofDays(10)));
            s.setNote("IT");
            subs.save(s);
        }
        return new TestDriver(p.id(), p.phone(), v.getId());
    }

    protected TestDriver eligible(String type, double lat, double lng) {
        return newDriver(type, "HYD", lat, lng, true, true, true);
    }
}
