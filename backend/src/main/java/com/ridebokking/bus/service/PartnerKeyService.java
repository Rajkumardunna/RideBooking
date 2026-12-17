package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusOperator;
import com.ridebokking.bus.domain.OperatorApiKey;
import com.ridebokking.bus.repo.BusRepositories.OperatorApiKeyRepository;
import com.ridebokking.bus.repo.BusRepositories.OperatorRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Partner API keys of bus operators: created by the operator OWNER, shown once, stored only as a hash, revocable. */
@Service
public class PartnerKeyService {
    public static final String PREFIX = "rbp_";
    static final int MAX_ACTIVE = 5;

    private final OperatorApiKeyRepository keys;
    private final OperatorRepository operators;
    private final AuditService audit;

    public PartnerKeyService(OperatorApiKeyRepository keys, OperatorRepository operators, AuditService audit) {
        this.keys = keys;
        this.operators = operators;
        this.audit = audit;
    }

    public record NewKey(OperatorApiKey key, String apiKey) {}

    @Transactional
    public NewKey create(OperatorAccess.Ctx ctx, String name) {
        if (!BusOperator.APPROVED.equals(ctx.operator().getStatus())) throw ApiException.forbidden("Your operator account must be approved first");
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.length() > 60) throw ApiException.badRequest("VALIDATION_FAILED", "Give the key a name (up to 60 characters), for example 'Our website'");
        if (keys.countByOperatorIdAndRevokedAtIsNull(ctx.operatorId()) >= MAX_ACTIVE) {
            throw ApiException.conflict("TOO_MANY_KEYS", "You can have up to " + MAX_ACTIVE + " active keys. Revoke one first.");
        }
        String raw = PREFIX + Refs.token(24);
        OperatorApiKey k = new OperatorApiKey();
        k.setOperatorId(ctx.operatorId());
        k.setName(n);
        k.setKeyPrefix(raw.substring(0, 10));
        k.setKeyHash(sha256(raw));
        k.setCreatedBy(ctx.userId());
        keys.save(k);
        audit.record(ctx.userId(), "PARTNER_API_KEY_CREATED", "OPERATOR_API_KEY", k.getId(), null, n + " " + k.getKeyPrefix() + "…", null);
        return new NewKey(k, raw);
    }

    public List<OperatorApiKey> list(Long operatorId) { return keys.findByOperatorIdOrderByCreatedAtDesc(operatorId); }

    @Transactional
    public OperatorApiKey revoke(OperatorAccess.Ctx ctx, Long keyId) {
        OperatorApiKey k = keys.findById(keyId).filter(x -> x.getOperatorId().equals(ctx.operatorId())).orElseThrow(() -> ApiException.notFound("API key"));
        if (k.getRevokedAt() == null) {
            k.setRevokedAt(Instant.now());
            keys.save(k);
            audit.record(ctx.userId(), "PARTNER_API_KEY_REVOKED", "OPERATOR_API_KEY", k.getId(), null, k.getName(), null);
        }
        return k;
    }

    public record Partner(Long operatorId, Long keyId) {}

    /** Checks the X-Api-Key header. Unknown or revoked key = 401; operator not approved (or suspended) = 403. */
    @Transactional
    public Partner authenticate(String raw) {
        if (raw == null || !raw.startsWith(PREFIX) || raw.length() > 100) throw ApiException.unauthorized("Send a valid API key in the X-Api-Key header");
        OperatorApiKey k = keys.findByKeyHash(sha256(raw)).filter(x -> x.getRevokedAt() == null)
                .orElseThrow(() -> ApiException.unauthorized("This API key is not valid or was revoked"));
        BusOperator op = operators.findById(k.getOperatorId()).orElseThrow(() -> ApiException.unauthorized("This API key is not valid"));
        if (!BusOperator.APPROVED.equals(op.getStatus()) && !BusOperator.SUSPENDED.equals(op.getStatus())) {
            throw ApiException.forbidden("Your operator account is " + op.getStatus().toLowerCase());
        }
        Instant now = Instant.now();
        if (k.getLastUsedAt() == null || Duration.between(k.getLastUsedAt(), now).toMinutes() >= 1) {
            k.setLastUsedAt(now);
            keys.save(k);
        }
        return new Partner(op.getId(), k.getId());
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
