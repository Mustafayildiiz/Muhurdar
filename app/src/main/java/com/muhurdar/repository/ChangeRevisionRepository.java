package com.muhurdar.repository;

import com.muhurdar.model.ChangeRevision;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChangeRevisionRepository extends JpaRepository<ChangeRevision, Long> {

  List<ChangeRevision> findByChangeIdOrderByRevisionAsc(Long changeId);

  Optional<ChangeRevision> findByChangeIdAndRevision(Long changeId, int revision);
}
