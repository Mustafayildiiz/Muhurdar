package com.muhurdar.repository;

import com.muhurdar.dto.RoleUserCount;
import com.muhurdar.model.Role;
import com.muhurdar.model.Theme;
import com.muhurdar.model.User;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

  /** Key of the PostgreSQL advisory lock that guards the manager hierarchy. */
  long HIERARCHY_LOCK_KEY = 8_001L;

  /** Key of the advisory lock that keeps one administrator. */
  long ADMINISTRATORS_LOCK_KEY = 8_002L;

  Optional<User> findByUsername(String username);

  @EntityGraph(attributePaths = "roles")
  Optional<User> findWithRolesByUsername(String username);

  /** Locks the user row so that parallel logins update the failure counter one after another. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from User u where u.id = :id")
  Optional<User> findByIdForUpdate(@Param("id") Long id);

  /**
   * Writes only the language: saving the whole entity could undo a failure counter or account lock
   * that a parallel login has just stored.
   */
  @Modifying
  @Query("update User u set u.locale = :locale, u.updatedAt = :updatedAt where u.id = :id")
  void updateLocale(
      @Param("id") Long id, @Param("locale") String locale, @Param("updatedAt") Instant updatedAt);

  /** Writes only the theme, for the same reason as {@link #updateLocale}. */
  @Modifying
  @Query("update User u set u.theme = :theme, u.updatedAt = :updatedAt where u.id = :id")
  void updateTheme(
      @Param("id") Long id, @Param("theme") Theme theme, @Param("updatedAt") Instant updatedAt);

  boolean existsByUsername(String username);

  boolean existsByIdAndActiveTrue(Long id);

  /** Loads the roles and managers of the users on one page. */
  @EntityGraph(attributePaths = {"roles", "manager"})
  List<User> findWithRolesAndManagerByIdIn(Collection<Long> ids);

  /** The roles in force now; empty when the user no longer exists. */
  @Query("select r.name from User u join u.roles r where u.username = :username")
  Set<Role> findRolesByUsername(@Param("username") String username);

  @Query(
      "select new com.muhurdar.dto.RoleUserCount(r.name, count(u))"
          + " from User u join u.roles r group by r.name")
  List<RoleUserCount> countUsersByRole();

  /** Reads the manager from the database even when the user is already loaded. */
  @Query("select u.manager.id from User u where u.id = :id")
  Optional<Long> findManagerId(@Param("id") Long id);

  /**
   * Makes changes of the manager hierarchy run one after another until the end of the transaction.
   * Two parallel changes could otherwise pass the cycle check and build a cycle together.
   */
  @Query(
      value =
          "select cast(pg_advisory_xact_lock(" + UserRepository.HIERARCHY_LOCK_KEY + ") as text)",
      nativeQuery = true)
  String lockManagerHierarchy();

  /**
   * Makes removals of administrators run one after another until the end of the transaction. Two
   * administrators could otherwise remove each other at the same time and leave nobody.
   */
  @Query(
      value =
          "select cast(pg_advisory_xact_lock("
              + UserRepository.ADMINISTRATORS_LOCK_KEY
              + ") as text)",
      nativeQuery = true)
  String lockAdministrators();

  List<User> findByManagerId(Long managerId);

  @Query(
      "select u from User u join u.roles r where r.name = :role and u.active = true order by u.id")
  List<User> findActiveByRole(@Param("role") Role role);

  @Query(
      "select u from User u join u.roles r"
          + " where r.name = :role and u.active = true and u.id <> :userId"
          + " order by u.fullName, u.username")
  List<User> findOtherActiveUsersWithRole(@Param("role") Role role, @Param("userId") Long userId);

  /**
   * Active users with a role, the one with the fewest pending approval steps first; equal numbers
   * are ordered by username.
   */
  @Query(
      "select u from User u join u.roles r"
          + " where r.name = :role and u.active = true and u.id not in :excluded"
          + " order by (select count(s) from ApprovalStep s"
          + " where s.approver = u and s.decision = com.muhurdar.model.Decision.PENDING),"
          + " u.username")
  List<User> findByLeastPendingSteps(
      @Param("role") Role role, @Param("excluded") Collection<Long> excluded, Limit limit);
}
