package com.muhurdar.repository;

import com.muhurdar.model.Theme;
import com.muhurdar.model.User;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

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

  List<User> findByManagerId(Long managerId);
}
