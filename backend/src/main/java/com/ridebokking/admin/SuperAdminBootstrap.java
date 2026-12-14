package com.ridebokking.admin;

import com.ridebokking.auth.AuthDtos;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.util.EnumSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * One-time creation of the first Super Admin on an empty hosted database (DEV / production profile),
 * where the testing seed accounts do not exist.
 *
 * <p>Off unless {@code RB_BOOTSTRAP_SUPER_ADMIN_ENABLED=true}. It then reads
 * {@code RB_BOOTSTRAP_SUPER_ADMIN_PHONE}, {@code RB_BOOTSTRAP_SUPER_ADMIN_NAME} and
 * {@code RB_BOOTSTRAP_SUPER_ADMIN_PASSWORD_HASH} (a BCrypt hash, never a plain password).
 * It creates the account only when no user with the SUPER_ADMIN role exists (any status), and never
 * changes an existing account. Phone number, hash and secrets are never written to the log.
 * Remove the variables after the first successful start.
 */
@Component
public class SuperAdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SuperAdminBootstrap.class);

    static final String AUDIT_ACTION = "SUPER_ADMIN_BOOTSTRAPPED";
    /** BCrypt: $2a$/$2b$/$2y$, two-digit cost, 53 characters of salt and hash. */
    private static final Pattern BCRYPT = Pattern.compile("^\\$2[aby]\\$(0[4-9]|[12][0-9]|3[01])\\$[./A-Za-z0-9]{53}$");
    private static final Pattern PHONE = Pattern.compile(AuthDtos.PHONE_REGEX);

    /** What the runner did; returned for tests and logged without any personal data or secret. */
    public enum Outcome { DISABLED, SKIPPED_SUPER_ADMIN_EXISTS, SKIPPED_PHONE_IN_USE, CREATED }

    private final UserRepository users;
    private final AuditService audit;
    private final boolean enabled;
    private final String phone;
    private final String name;
    private final String passwordHash;

    public SuperAdminBootstrap(UserRepository users, AuditService audit,
                               @Value("${RB_BOOTSTRAP_SUPER_ADMIN_ENABLED:false}") boolean enabled,
                               @Value("${RB_BOOTSTRAP_SUPER_ADMIN_PHONE:}") String phone,
                               @Value("${RB_BOOTSTRAP_SUPER_ADMIN_NAME:}") String name,
                               @Value("${RB_BOOTSTRAP_SUPER_ADMIN_PASSWORD_HASH:}") String passwordHash) {
        this.users = users;
        this.audit = audit;
        this.enabled = enabled;
        this.phone = phone == null ? "" : phone.trim();
        this.name = name == null ? "" : name.trim();
        this.passwordHash = passwordHash == null ? "" : passwordHash.trim();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        bootstrap();
    }

    @Transactional
    public Outcome bootstrap() {
        if (!enabled) {
            return Outcome.DISABLED;
        }
        // Misconfiguration fails the start loudly; messages name the variable, never its value.
        if (!PHONE.matcher(phone).matches()) {
            throw new IllegalStateException("RB_BOOTSTRAP_SUPER_ADMIN_PHONE must be a valid 10-digit mobile number");
        }
        if (name.isEmpty() || name.length() > 120) {
            throw new IllegalStateException("RB_BOOTSTRAP_SUPER_ADMIN_NAME must be 1 to 120 characters");
        }
        if (!BCRYPT.matcher(passwordHash).matches()) {
            throw new IllegalStateException("RB_BOOTSTRAP_SUPER_ADMIN_PASSWORD_HASH must be a BCrypt hash ($2a$/$2b$/$2y$), not a plain password");
        }
        if (users.existsWithRole(Role.SUPER_ADMIN)) {
            log.info("Super Admin bootstrap skipped: a Super Admin already exists. Remove the RB_BOOTSTRAP_SUPER_ADMIN_* variables.");
            return Outcome.SKIPPED_SUPER_ADMIN_EXISTS;
        }
        if (users.existsByPhone(phone)) {
            log.warn("Super Admin bootstrap skipped: the configured mobile number already has an account. "
                    + "No account was changed. Use a different number, or grant the role from an existing Super Admin.");
            return Outcome.SKIPPED_PHONE_IN_USE;
        }
        User u = new User();
        u.setPhone(phone);
        u.setFullName(name);
        u.setPasswordHash(passwordHash);
        u.setPhoneVerified(false); // same as staff created by a Super Admin
        u.setRoles(EnumSet.of(Role.CUSTOMER, Role.SUPER_ADMIN));
        users.save(u);
        audit.record(null, AUDIT_ACTION, "USER", u.getId(), null, new TreeSet<>(u.getRoles()),
                "One-time Super Admin bootstrap from environment");
        log.info("Super Admin bootstrap: created Super Admin account id={}. Remove the RB_BOOTSTRAP_SUPER_ADMIN_* variables and restart.",
                u.getId());
        return Outcome.CREATED;
    }
}
