package com.muhurdar.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Detail rows belonging to {@link ChangeType#SYSTEM_CHANGE} records. */
@Entity
@Table(name = "system_change_details")
public class SystemChangeDetail {

  @Id
  @Column(name = "change_id")
  private Long changeId;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @MapsId
  @JoinColumn(name = "change_id")
  private Change change;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "target_system_id", nullable = false)
  private TargetSystem targetSystem;

  @Column(columnDefinition = "text")
  private String steps;

  @Column(name = "backout_plan", columnDefinition = "text")
  private String backoutPlan;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false, columnDefinition = "jsonb")
  private List<String> checklist = new ArrayList<>();

  public SystemChangeDetail() {}

  public Long getChangeId() {
    return changeId;
  }

  public void setChangeId(Long changeId) {
    this.changeId = changeId;
  }

  public Change getChange() {
    return change;
  }

  public void setChange(Change change) {
    this.change = change;
  }

  public TargetSystem getTargetSystem() {
    return targetSystem;
  }

  public void setTargetSystem(TargetSystem targetSystem) {
    this.targetSystem = targetSystem;
  }

  public String getSteps() {
    return steps;
  }

  public void setSteps(String steps) {
    this.steps = steps;
  }

  public String getBackoutPlan() {
    return backoutPlan;
  }

  public void setBackoutPlan(String backoutPlan) {
    this.backoutPlan = backoutPlan;
  }

  public List<String> getChecklist() {
    return checklist;
  }

  public void setChecklist(List<String> checklist) {
    this.checklist = checklist;
  }
}
