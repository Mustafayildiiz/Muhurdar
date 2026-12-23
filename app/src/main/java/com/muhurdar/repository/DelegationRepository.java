package com.muhurdar.repository;

import com.muhurdar.model.Delegation;
import com.muhurdar.model.Role;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DelegationRepository extends JpaRepository<Delegation, Long> {

  @Query(
      "select count(d) > 0 from Delegation d"
          + " where d.fromUser.id = :fromUserId and d.toUser.id = :toUserId and d.role = :role"
          + " and d.startsAt <= :now and d.endsAt > :now")
  boolean existsActive(
      @Param("fromUserId") Long fromUserId,
      @Param("toUserId") Long toUserId,
      @Param("role") Role role,
      @Param("now") Instant now);

  boolean existsByFromUserIdAndToUserIdAndRoleAndEndsAtLessThanEqual(
      Long fromUserId, Long toUserId, Role role, Instant now);

  List<Delegation> findByFromUserId(Long fromUserId);

  List<Delegation> findByToUserId(Long toUserId);

  List<Delegation> findByFromUserIdAndRoleAndEndsAtAfter(Long fromUserId, Role role, Instant now);

  List<Delegation> findByEndsAtBefore(Instant now);
}
