package com.inventory.manager.controller;

import com.inventory.manager.dto.AdminAuditLogResponseDto;
import com.inventory.manager.entity.AdminActionType;
import com.inventory.manager.service.AdminService;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/admin/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
public class AdminAuditLogController {

    private final AdminService adminService;

    public AdminAuditLogController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping
    public ResponseEntity<Page<AdminAuditLogResponseDto>> getAuditLogs(
            @RequestParam(required = false) AdminActionType action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) Long targetUserId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @ParameterObject @PageableDefault(size = 20, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(adminService.getAuditLogs(action, actorId, targetUserId, from, to, pageable));
    }
}
