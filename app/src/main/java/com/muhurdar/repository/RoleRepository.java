package com.muhurdar.repository;

import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<RoleEntity, Long> {

  Optional<RoleEntity> findByName(Role name);

  List<RoleEntity> findByNameIn(Collection<Role> names);
}
