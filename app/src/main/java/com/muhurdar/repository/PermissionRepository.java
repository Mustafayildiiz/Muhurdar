package com.muhurdar.repository;

import com.muhurdar.model.Permission;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PermissionRepository extends JpaRepository<Permission, Long> {

  Optional<Permission> findByCode(String code);

  List<Permission> findBySystemId(Long systemId);
}
