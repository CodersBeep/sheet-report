package com.sheetreport.auth;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface UserRepository extends JpaRepository<UserEntity, UUID> {
    Optional<UserEntity> findByEmail(String email);
    boolean existsByEmail(String email);
}

interface WorkspaceRepository extends JpaRepository<WorkspaceEntity, UUID> {
    Optional<WorkspaceEntity> findByStripeCustomerId(String stripeCustomerId);
}

interface MembershipRepository extends JpaRepository<MembershipEntity, MembershipEntity.Key> {
    List<MembershipEntity> findByUserId(UUID userId);
}

interface AuthTokenRepository extends JpaRepository<AuthTokenEntity, UUID> {
    Optional<AuthTokenEntity> findByTokenHash(String tokenHash);
    List<AuthTokenEntity> findByUserIdAndTypeAndUsedAtIsNull(UUID userId, String type);
}
