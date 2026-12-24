package com.muhurdar.repository;

import com.muhurdar.model.Delegation;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

  @Query(
      "select u from Delegation d join d.toUser u"
          + " where d.fromUser.id = :fromUserId and d.role = :role"
          + " and d.startsAt <= :now and d.endsAt > :now order by u.id")
  List<User> findActiveDelegates(
      @Param("fromUserId") Long fromUserId, @Param("role") Role role, @Param("now") Instant now);

  boolean existsByFromUserIdAndToUserIdAndRoleAndEndsAtLessThanEqual(
      Long fromUserId, Long toUserId, Role role, Instant now);

  @EntityGraph(attributePaths = {"fromUser", "toUser"})
  @Query(
      "select d from Delegation d where d.fromUser.id = :userId or d.toUser.id = :userId"
          + " order by d.startsAt desc, d.id desc")
  List<Delegation> findGivenOrReceived(@Param("userId") Long userId);

  /**
   * Whether somebody already gave the role away for a part of the period, to whomever. A delegation
   * that has ended does not count, and one may start at the moment another ends.
   */
  @Query(
      "select count(d) > 0 from Delegation d"
          + " where d.fromUser.id = :fromUserId and d.role = :role and d.endsAt > :now"
          + " and d.startsAt < :endsAt and d.endsAt > :startsAt")
  boolean existsOverlapping(
      @Param("fromUserId") Long fromUserId,
      @Param("role") Role role,
      @Param("startsAt") Instant startsAt,
      @Param("endsAt") Instant endsAt,
      @Param("now") Instant now);

  List<Delegation> findByFromUserId(Long fromUserId);

  List<Delegation> findByToUserId(Long toUserId);

  List<Delegation> findByFromUserIdAndRoleAndEndsAtAfter(Long fromUserId, Role role, Instant now);

  /** Delegations that are over without anybody having recorded it; the rows are locked. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select d from Delegation d where d.closedAt is null and d.endsAt <= :now order by d.id")
  List<Delegation> findUnrecordedExpired(@Param("now") Instant now);
}
