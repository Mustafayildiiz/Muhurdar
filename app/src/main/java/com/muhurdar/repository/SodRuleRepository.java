package com.muhurdar.repository;

import com.muhurdar.model.SodRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SodRuleRepository extends JpaRepository<SodRule, Long> {

  List<SodRule> findByPermissionAIdOrPermissionBId(Long permissionAId, Long permissionBId);
}
