package com.muhurdar.repository;

import com.muhurdar.model.UserPermission;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserPermissionRepository extends JpaRepository<UserPermission, Long> {

  List<UserPermission> findByUserIdAndRevokedAtIsNull(Long userId);

  List<UserPermission> findByUserIdAndRevokedAtIsNullAndValidUntilAfter(Long userId, Instant now);

  List<UserPermission> findByRevokedAtIsNullAndValidUntilBefore(Instant now);
}
