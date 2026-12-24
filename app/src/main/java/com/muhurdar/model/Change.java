package com.muhurdar.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/** Core change record covering system changes, access requests, and revocations. */
@Entity
@Table(name = "changes")
public class Change {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private ChangeType type;

  @Column(nullable = false, length = 200)
  private String title;

  @Column(columnDefinition = "text")
  private String description;

  @Enumerated(EnumType.STRING)
  @Column(name = "risk_level", nullable = false, length = 16)
  private RiskLevel riskLevel;

  @Enumerated(EnumType.STRING)
  @Column(name = "risk_floor", nullable = false, length = 16)
  private RiskLevel riskFloor;

  /** The level an approver has raised the risk to; null as long as nobody did. */
  @Enumerated(EnumType.STRING)
  @Column(name = "raised_risk_floor", length = 16)
  private RiskLevel raisedRiskFloor;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private ChangeStatus status;

  @Column(nullable = false)
  private int revision = 1;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "requester_id", nullable = false)
  private User requester;

  @Column(name = "planned_at")
  private Instant plannedAt;

  @Enumerated(EnumType.STRING)
  @Column(length = 32)
  private Outcome outcome;

  @Column(name = "result_note", columnDefinition = "text")
  private String resultNote;

  @Column(name = "cancelled_at")
  private Instant cancelledAt;

  /** Empty until the record is stored: Spring Data takes a set version for an existing row. */
  @Version
  @Column(nullable = false)
  private Long version;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  public Change() {}

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public ChangeType getType() {
    return type;
  }

  public void setType(ChangeType type) {
    this.type = type;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public RiskLevel getRiskLevel() {
    return riskLevel;
  }

  public void setRiskLevel(RiskLevel riskLevel) {
    this.riskLevel = riskLevel;
  }

  public RiskLevel getRiskFloor() {
    return riskFloor;
  }

  public void setRiskFloor(RiskLevel riskFloor) {
    this.riskFloor = riskFloor;
  }

  public RiskLevel getRaisedRiskFloor() {
    return raisedRiskFloor;
  }

  public void setRaisedRiskFloor(RiskLevel raisedRiskFloor) {
    this.raisedRiskFloor = raisedRiskFloor;
  }

  public ChangeStatus getStatus() {
    return status;
  }

  public void setStatus(ChangeStatus status) {
    this.status = status;
  }

  public int getRevision() {
    return revision;
  }

  public void setRevision(int revision) {
    this.revision = revision;
  }

  public User getRequester() {
    return requester;
  }

  public void setRequester(User requester) {
    this.requester = requester;
  }

  public Instant getPlannedAt() {
    return plannedAt;
  }

  public void setPlannedAt(Instant plannedAt) {
    this.plannedAt = plannedAt;
  }

  public Outcome getOutcome() {
    return outcome;
  }

  public void setOutcome(Outcome outcome) {
    this.outcome = outcome;
  }

  public String getResultNote() {
    return resultNote;
  }

  public void setResultNote(String resultNote) {
    this.resultNote = resultNote;
  }

  public Instant getCancelledAt() {
    return cancelledAt;
  }

  public void setCancelledAt(Instant cancelledAt) {
    this.cancelledAt = cancelledAt;
  }

  public Long getVersion() {
    return version;
  }

  public void setVersion(Long version) {
    this.version = version;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(Instant createdAt) {
    this.createdAt = createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public void setUpdatedAt(Instant updatedAt) {
    this.updatedAt = updatedAt;
  }
}
