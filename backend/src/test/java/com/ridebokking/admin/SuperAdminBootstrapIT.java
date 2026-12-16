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
        // All integration tests share one database. This number must not be used by any other test:
        // AuthFlowIT registers 9876500002, so using it here failed whenever AuthFlowIT ran first.
        String phone = "9876509901";
        assertThat(users.existsByPhone(phone)).as("test number must be unused before the bootstrap").isFalse();
        long before = users.count();
        SuperAdminBootstrap b = new SuperAdminBootstrap(users, audit, true, phone, "Second Admin",
                encoder.encode("Unused" + System.nanoTime() + "1"));
        assertThat(b.bootstrap()).isEqualTo(SuperAdminBootstrap.Outcome.SKIPPED_SUPER_ADMIN_EXISTS);
        assertThat(users.count()).isEqualTo(before);
        assertThat(users.existsByPhone(phone)).isFalse();
    }
}
