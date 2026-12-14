package com.ridebokking.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ridebokking.admin.SuperAdminBootstrap.Outcome;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Unit tests for every Super Admin bootstrap case. No database: the repository and audit are small fakes
 * (Mockito's inline mock maker cannot attach because surefire runs with -XX:+DisableAttachMechanism).
 */
@ExtendWith(OutputCaptureExtension.class)
class SuperAdminBootstrapTest {

    private static final String PHONE = "9876500001";
    private static final String NAME = "Bootstrap Super Admin";
    // Generated per run: no fixed password or hash lives in the source.
    private static final String PLAIN = "Unit" + System.nanoTime() + "x";
    private static final String HASH = new BCryptPasswordEncoder(4).encode(PLAIN);

    /** Fake state: what the database answers and what was written. */
    private boolean superAdminExists;
    private boolean phoneInUse;
    private final List<User> saved = new ArrayList<>();
    private final List<Object[]> audits = new ArrayList<>();
    private int repoCalls;

    private UserRepository users;
    private AuditService audit;

    @BeforeEach
    void setUp() {
        users = (UserRepository) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {UserRepository.class},
                (proxy, m, a) -> {
                    repoCalls++;
                    switch (m.getName()) {
                        case "existsWithRole": return a[0] == Role.SUPER_ADMIN && superAdminExists;
                        case "existsByPhone": return phoneInUse;
                        case "save": { User u = (User) a[0]; u.setId(4242L); saved.add(u); return u; }
                        default: throw new UnsupportedOperationException(m.getName());
                    }
                });
        audit = new AuditService(null) {
            @Override
            public com.ridebokking.common.audit.AuditLog record(Long actor, String action, String type, Object id,
                                                                Object oldV, Object newV, String reason) {
                audits.add(new Object[] {actor, action, type, id, oldV, newV, reason});
                return null;
            }
        };
    }

    private SuperAdminBootstrap bootstrap(boolean enabled, String phone, String name, String hash) {
        return new SuperAdminBootstrap(users, audit, enabled, phone, name, hash);
    }

    @Test
    void disabledByDefaultDoesNothing() throws Exception {
        SuperAdminBootstrap b = bootstrap(false, PHONE, NAME, HASH);
        assertThat(b.bootstrap()).isEqualTo(Outcome.DISABLED);
        b.run(null);
        assertThat(repoCalls).isZero();
        assertThat(audits).isEmpty();
    }

    @Test
    void disabledIgnoresEvenInvalidValues() {
        assertThat(bootstrap(false, "", "", "").bootstrap()).isEqualTo(Outcome.DISABLED);
        assertThat(repoCalls).isZero();
        assertThat(audits).isEmpty();
    }

    @Test
    void createsSuperAdminWhenNoneExists(CapturedOutput out) {
        assertThat(bootstrap(true, " " + PHONE + " ", " " + NAME + " ", " " + HASH + " ").bootstrap())
                .isEqualTo(Outcome.CREATED);

        assertThat(saved).hasSize(1);
        User u = saved.get(0);
        assertThat(u.getPhone()).isEqualTo(PHONE);
        assertThat(u.getFullName()).isEqualTo(NAME);
        assertThat(u.getPasswordHash()).isEqualTo(HASH);
        assertThat(new BCryptPasswordEncoder().matches(PLAIN, u.getPasswordHash())).isTrue();
        assertThat(u.getRoles()).isEqualTo(EnumSet.of(Role.CUSTOMER, Role.SUPER_ADMIN));
        assertThat(u.getStatus()).isEqualTo(User.ACTIVE);
        assertThat(u.isTestAccount()).isFalse();
        assertThat(audits).hasSize(1);
        Object[] row = audits.get(0);
        assertThat(row[0]).isNull(); // no signed-in actor at start-up
        assertThat(row[1]).isEqualTo(SuperAdminBootstrap.AUDIT_ACTION);
        assertThat(row[3]).isEqualTo(4242L);
        assertThat(String.valueOf(row[5])).doesNotContain(HASH).doesNotContain(PHONE);

        assertThat(out.getAll()).contains("created Super Admin account id=4242");
        assertNoSecretsLogged(out);
    }

    @Test
    void skipsWhenSuperAdminAlreadyExists(CapturedOutput out) {
        superAdminExists = true;

        assertThat(bootstrap(true, PHONE, NAME, HASH).bootstrap()).isEqualTo(Outcome.SKIPPED_SUPER_ADMIN_EXISTS);

        assertThat(saved).isEmpty();
        assertThat(audits).isEmpty();
        assertThat(out.getAll()).contains("a Super Admin already exists");
        assertNoSecretsLogged(out);
    }

    @Test
    void skipsWithoutChangingAnExistingAccountWithThatPhone(CapturedOutput out) {
        phoneInUse = true;

        assertThat(bootstrap(true, PHONE, NAME, HASH).bootstrap()).isEqualTo(Outcome.SKIPPED_PHONE_IN_USE);

        assertThat(saved).isEmpty();
        assertThat(audits).isEmpty();
        assertNoSecretsLogged(out);
    }

    @Test
    void rejectsInvalidPhone() {
        assertFailsNaming(bootstrap(true, "12345", NAME, HASH), "RB_BOOTSTRAP_SUPER_ADMIN_PHONE", "12345");
        assertFailsNaming(bootstrap(true, "", NAME, HASH), "RB_BOOTSTRAP_SUPER_ADMIN_PHONE", null);
    }

    @Test
    void rejectsMissingOrTooLongName() {
        assertFailsNaming(bootstrap(true, PHONE, "  ", HASH), "RB_BOOTSTRAP_SUPER_ADMIN_NAME", null);
        assertFailsNaming(bootstrap(true, PHONE, "a".repeat(121), HASH), "RB_BOOTSTRAP_SUPER_ADMIN_NAME", null);
    }

    @Test
    void rejectsPlainPasswordOrMissingHashWithoutEchoingIt() {
        assertFailsNaming(bootstrap(true, PHONE, NAME, PLAIN), "RB_BOOTSTRAP_SUPER_ADMIN_PASSWORD_HASH", PLAIN);
        assertFailsNaming(bootstrap(true, PHONE, NAME, ""), "RB_BOOTSTRAP_SUPER_ADMIN_PASSWORD_HASH", null);
        assertFailsNaming(bootstrap(true, PHONE, NAME, HASH.substring(0, HASH.length() - 1)),
                "RB_BOOTSTRAP_SUPER_ADMIN_PASSWORD_HASH", HASH);
    }

    @Test
    void acceptsAllBcryptPrefixes() {
        String body = HASH.substring(3); // "10$..." or "04$..." after the "$2a" prefix
        for (String prefix : new String[] {"$2a", "$2b", "$2y"}) {
            assertThat(bootstrap(true, PHONE, NAME, prefix + body).bootstrap()).isEqualTo(Outcome.CREATED);
        }
    }

    private void assertFailsNaming(SuperAdminBootstrap b, String variable, String mustNotAppear) {
        assertThatThrownBy(b::bootstrap)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(variable)
                .satisfies(e -> {
                    if (mustNotAppear != null) assertThat(e.getMessage()).doesNotContain(mustNotAppear);
                });
        assertThat(saved).isEmpty();
        assertThat(audits).isEmpty();
    }

    private static void assertNoSecretsLogged(CapturedOutput out) {
        assertThat(out.getAll()).doesNotContain(PHONE).doesNotContain(HASH).doesNotContain(PLAIN);
    }
}
