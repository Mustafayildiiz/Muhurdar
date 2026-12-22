package com.muhurdar.repository;

import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ChangeRepository
    extends JpaRepository<Change, Long>, JpaSpecificationExecutor<Change> {

  List<Change> findByRequesterId(Long requesterId);

  List<Change> findByStatus(ChangeStatus status);
}
