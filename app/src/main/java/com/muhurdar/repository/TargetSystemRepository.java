package com.muhurdar.repository;

import com.muhurdar.model.TargetSystem;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TargetSystemRepository extends JpaRepository<TargetSystem, Long> {

  Optional<TargetSystem> findByName(String name);
}
