package com.muhurdar.repository;

import com.muhurdar.model.AuditLog;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/**
 * Append-only repository for {@link AuditLog}. Deliberately does not extend JpaRepository or
 * JpaSpecificationExecutor so no delete or bulk-update operations are exposed.
 */
public interface AuditLogRepository extends Repository<AuditLog, Long> {

  AuditLog save(AuditLog auditLog);

  Optional<AuditLog> findById(Long id);

  List<AuditLog> findAll();

  Page<AuditLog> findAll(Pageable pageable);

  long count();
}
