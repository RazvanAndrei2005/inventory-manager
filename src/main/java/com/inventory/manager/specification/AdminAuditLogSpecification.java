package com.inventory.manager.specification;

import com.inventory.manager.entity.AdminActionType;
import com.inventory.manager.entity.AdminAuditLog;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;

/**
 * Dynamic JPA specifications for querying admin audit log entries.
 */
public class AdminAuditLogSpecification {

    private AdminAuditLogSpecification() {
    }

    public static Specification<AdminAuditLog> filterLogs(
            AdminActionType action,
            Long actorId,
            Long targetUserId,
            Instant from,
            Instant to) {
        Specification<AdminAuditLog> spec = (root, query, cb) -> cb.conjunction();
        if (action != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("action"), action));
        }
        if (actorId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("actorId"), actorId));
        }
        if (targetUserId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("targetUserId"), targetUserId));
        }
        if (from != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from));
        }
        if (to != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("createdAt"), to));
        }
        return spec;
    }
}
