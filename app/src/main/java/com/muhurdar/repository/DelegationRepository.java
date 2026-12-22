package com.muhurdar.repository;

import com.muhurdar.model.Delegation;
import com.muhurdar.model.Role;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DelegationRepository extends JpaRepository<Delegation, Long> {

  List<Delegation> findByFromUserId(Long fromUserId);

  List<Delegation> findByToUserId(Long toUserId);

  List<Delegation> findByFromUserIdAndRoleAndEndsAtAfter(Long fromUserId, Role role, Instant now);

  List<Delegation> findByEndsAtBefore(Instant now);
}
