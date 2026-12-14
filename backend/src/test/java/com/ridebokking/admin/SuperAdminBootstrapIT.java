package com.ridebokking.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.user.Role;
import com.ridebokking.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Runs the bootstrap against the real PostgreSQL schema with the testing seed accounts. */
class SuperAdminBootstrapIT extends IntegrationTestBase {

    @Autowired UserRepository users;
    @Autowired AuditService audit;
    @Autowired PasswordEncoder encoder;
    @Autowired SuperAdminBootstrap startupBootstrap;

    @Test
    void roleQueryWorksOnPostgres() {
        assertThat(users.existsWithRole(Role.SUPER_ADMIN)).isTrue(); // seeded testing Super Admin
        assertThat(users.existsWithRole(Role.CUSTOMER)).isTrue();
    }

    @Test
    void startupBeanIsDisabledByDefault() {
        assertThat(startupBootstrap.bootstrap()).isEqualTo(SuperAdminBootstrap.Outcome.DISABLED);
    }

    @Test
    void enabledBootstrapDoesNotCreateASecondSuperAdmin() {
        long before = users.count();
        SuperAdminBootstrap b = new SuperAdminBootstrap(users, audit, true, "9876500002", "Second Admin",
                encoder.encode("Unused" + System.nanoTime() + "1"));
        assertThat(b.bootstrap()).isEqualTo(SuperAdminBootstrap.Outcome.SKIPPED_SUPER_ADMIN_EXISTS);
        assertThat(users.count()).isEqualTo(before);
        assertThat(users.existsByPhone("9876500002")).isFalse();
    }
}
