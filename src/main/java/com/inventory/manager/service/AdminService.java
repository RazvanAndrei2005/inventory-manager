package com.inventory.manager.service;

import com.inventory.manager.dto.AdminAuditLogResponseDto;
import com.inventory.manager.dto.UserResponseDto;
import com.inventory.manager.entity.AdminActionType;
import com.inventory.manager.entity.AdminAuditLog;
import com.inventory.manager.entity.Role;
import com.inventory.manager.entity.User;
import com.inventory.manager.exception.ConflictException;
import com.inventory.manager.exception.ResourceNotFoundException;
import com.inventory.manager.repository.AdminAuditLogRepository;
import com.inventory.manager.repository.RefreshTokenRepository;
import com.inventory.manager.repository.UserRepository;
import com.inventory.manager.specification.AdminAuditLogSpecification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AdminAuditLogRepository adminAuditLogRepository;

    public AdminService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            AdminAuditLogRepository adminAuditLogRepository) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.adminAuditLogRepository = adminAuditLogRepository;
    }

    @Transactional(readOnly = true)
    public Page<UserResponseDto> getAllUsers(Pageable pageable) {
        return userRepository.findAll(pageable).map(this::toDto);
    }

    @Transactional(readOnly = true)
    public UserResponseDto getUserById(Long userId) {
        return toDto(findUser(userId));
    }

    @Transactional
    public UserResponseDto updateUserRole(Long currentAdminId, Long userId, Role newRole) {
        if (userId.equals(currentAdminId)) {
            throw new ConflictException("You cannot change your own role");
        }
        User user = findUser(userId);
        Role previousRole = user.getRole();
        if (previousRole == newRole) {
            return toDto(user);
        }
        user.setRole(newRole);
        User saved = userRepository.save(user);
        recordAudit(
                AdminActionType.ROLE_CHANGED,
                currentAdminId,
                saved,
                previousRole.name(),
                newRole.name());
        return toDto(saved);
    }

    @Transactional
    public UserResponseDto updateUserStatus(Long currentAdminId, Long userId, boolean enabled) {
        if (userId.equals(currentAdminId)) {
            throw new ConflictException("You cannot change your own account status");
        }
        User user = findUser(userId);
        boolean previousEnabled = user.isEnabled();
        if (previousEnabled == enabled) {
            return toDto(user);
        }
        user.setEnabled(enabled);
        User saved = userRepository.save(user);
        if (!enabled) {
            refreshTokenRepository.revokeAllByUserId(userId);
        }
        recordAudit(
                AdminActionType.STATUS_CHANGED,
                currentAdminId,
                saved,
                String.valueOf(previousEnabled),
                String.valueOf(enabled));
        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public Page<AdminAuditLogResponseDto> getAuditLogs(
            AdminActionType action,
            Long actorId,
            Long targetUserId,
            Instant from,
            Instant to,
            Pageable pageable) {
        return adminAuditLogRepository
                .findAll(AdminAuditLogSpecification.filterLogs(action, actorId, targetUserId, from, to), pageable)
                .map(this::toAuditDto);
    }

    private void recordAudit(
            AdminActionType action,
            Long actorId,
            User target,
            String previousValue,
            String newValue) {
        String actorUsername = userRepository.findById(actorId)
                .map(User::getUsername)
                .orElse("unknown");

        AdminAuditLog entry = new AdminAuditLog();
        entry.setAction(action);
        entry.setActorId(actorId);
        entry.setActorUsername(actorUsername);
        entry.setTargetUserId(target.getId());
        entry.setTargetUsername(target.getUsername());
        entry.setPreviousValue(previousValue);
        entry.setNewValue(newValue);
        entry.setCreatedAt(Instant.now());
        adminAuditLogRepository.save(entry);
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
    }

    private UserResponseDto toDto(User user) {
        return new UserResponseDto(user.getId(), user.getUsername(), user.getEmail(), user.getRole(), user.isEnabled());
    }

    private AdminAuditLogResponseDto toAuditDto(AdminAuditLog log) {
        return new AdminAuditLogResponseDto(
                log.getId(),
                log.getAction(),
                log.getActorId(),
                log.getActorUsername(),
                log.getTargetUserId(),
                log.getTargetUsername(),
                log.getPreviousValue(),
                log.getNewValue(),
                log.getCreatedAt());
    }
}