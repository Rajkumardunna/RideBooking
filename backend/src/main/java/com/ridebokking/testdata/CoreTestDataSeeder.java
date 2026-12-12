package com.ridebokking.testdata;

import com.ridebokking.geo.GeoRepositories.AdminCityScopeRepository;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * TESTING ONLY: creates the fixed test accounts (see TestAccounts). Safe to run many times.
 * Module seeders (bus, rides ...) run after this one (higher @Order) and use these accounts.
 */
@Component
@Profile("testing")
@Order(10)
public class CoreTestDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CoreTestDataSeeder.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final CityRepository cities;
    private final AdminCityScopeRepository scopes;

    public CoreTestDataSeeder(UserRepository users, PasswordEncoder encoder, CityRepository cities, AdminCityScopeRepository scopes) {
        this.users = users;
        this.encoder = encoder;
        this.cities = cities;
        this.scopes = scopes;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String hash = encoder.encode(TestAccounts.PASSWORD);
        user(TestAccounts.SUPER_ADMIN, "Test Super Admin", "MALE", hash, Role.SUPER_ADMIN);
        User cityAdmin = user(TestAccounts.CITY_ADMIN_HYD, "Test City Admin (Hyderabad)", "FEMALE", hash, Role.CITY_ADMIN);
        cities.findByCodeIgnoreCase("HYD").ifPresent(c -> scopes.add(cityAdmin.getId(), c.getId()));
        user(TestAccounts.SUPPORT_ADMIN, "Test Support Admin", "MALE", hash, Role.SUPPORT_ADMIN);
        user(TestAccounts.OPERATOR_OWNER, "Test Operator Owner", "MALE", hash);
        user(TestAccounts.OPERATOR_BOARDING, "Test Boarding Staff", "MALE", hash);
        user(TestAccounts.OPERATOR2_OWNER, "Test Operator Two Owner", "FEMALE", hash);
        user(TestAccounts.CUSTOMER_MALE, "Test Customer Ravi", "MALE", hash);
        user(TestAccounts.CUSTOMER_FEMALE, "Test Customer Lakshmi", "FEMALE", hash);
        user(TestAccounts.CUSTOMER_3, "Test Customer Arjun", "MALE", hash);
        user(TestAccounts.DRIVER_BIKE, "Test Driver Bike", "MALE", hash);
        user(TestAccounts.DRIVER_AUTO, "Test Driver Auto", "MALE", hash);
        user(TestAccounts.DRIVER_CAB, "Test Driver Cab", "FEMALE", hash);
        user(TestAccounts.DRIVER_CARPOOL, "Test Driver Carpool", "MALE", hash);
        user(TestAccounts.DRIVER_PENDING, "Test Driver Pending", "MALE", hash);
        log.info("Testing accounts ready (password {} / OTP 123456). NOT for production.", TestAccounts.PASSWORD);
    }

    private User user(String phone, String name, String gender, String hash, Role... extra) {
        return users.findByPhone(phone).orElseGet(() -> {
            User u = new User();
            u.setPhone(phone);
            u.setFullName(name);
            u.setGender(gender);
            u.setDateOfBirth(LocalDate.of(1990, 6, 15));
            u.setPasswordHash(hash);
            u.setPhoneVerified(true);
            u.setTestAccount(true);
            u.setReferralCode("RBT" + phone.substring(phone.length() - 4));
            Set<Role> roles = EnumSet.of(Role.CUSTOMER);
            roles.addAll(Set.of(extra));
            u.setRoles(roles);
            return users.save(u);
        });
    }
}
