package com.muhurdar.repository;

import com.muhurdar.model.SodRule;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SodRuleRepository extends JpaRepository<SodRule, Long> {

  List<SodRule> findByPermissionAIdOrPermissionBId(Long permissionAId, Long permissionBId);

  @EntityGraph(attributePaths = {"permissionA", "permissionB"})
  @Query("select r from SodRule r")
  List<SodRule> findAllWithPermissions();

  /** The order of the pair does not matter: A-B and B-A are the same rule. */
  @Query(
      """
      select count(r) > 0 from SodRule r
      where (r.permissionA.id = :first and r.permissionB.id = :second)
         or (r.permissionA.id = :second and r.permissionB.id = :first)
      """)
  boolean existsPair(@Param("first") Long first, @Param("second") Long second);
}
