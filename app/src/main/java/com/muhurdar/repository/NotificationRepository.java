package com.muhurdar.repository;

import com.muhurdar.model.Notification;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Several notifications may share one moment, so the lists also order by the id. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

  @EntityGraph(attributePaths = "change")
  Page<Notification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

  @EntityGraph(attributePaths = "change")
  Page<Notification> findByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(
      Long userId, Pageable pageable);

  long countByUserIdAndReadAtIsNull(Long userId);

  Optional<Notification> findByIdAndUserId(Long id, Long userId);
}
