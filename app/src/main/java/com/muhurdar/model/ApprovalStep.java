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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;

/** One step in the ordered approval chain of a change revision. */
@Entity
@Table(
    name = "approval_steps",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_approval_steps_order",
            columnNames = {"change_id", "revision", "step_order"}))
public class ApprovalStep {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "change_id", nullable = false)
  private Change change;

  @Column(nullable = false)
  private int revision;

  @Column(name = "step_order", nullable = false)
  private int stepOrder;

  @Enumerated(EnumType.STRING)
  @Column(name = "required_role", nullable = false, length = 32)
  private Role requiredRole;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "approver_id", nullable = false)
  private User approver;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "acted_by_id")
  private User actedBy;

  @Column(name = "acted_as_delegate", nullable = false)
  private boolean actedAsDelegate = false;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Decision decision = Decision.PENDING;

  @Column(columnDefinition = "text")
  private String comment;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "added_by_risk_raise", nullable = false)
  private boolean addedByRiskRaise = false;

  /** Null until the step is stored; a value would make Spring Data take it for a stored one. */
  @Version
  @Column(nullable = false)
  private Long version;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  public ApprovalStep() {}

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public Change getChange() {
    return change;
  }

  public void setChange(Change change) {
    this.change = change;
  }

  public int getRevision() {
    return revision;
  }

  public void setRevision(int revision) {
    this.revision = revision;
  }

  public int getStepOrder() {
    return stepOrder;
  }

  public void setStepOrder(int stepOrder) {
    this.stepOrder = stepOrder;
  }

  public Role getRequiredRole() {
    return requiredRole;
  }

  public void setRequiredRole(Role requiredRole) {
    this.requiredRole = requiredRole;
  }

  public User getApprover() {
    return approver;
  }

  public void setApprover(User approver) {
    this.approver = approver;
  }

  public User getActedBy() {
    return actedBy;
  }

  public void setActedBy(User actedBy) {
    this.actedBy = actedBy;
  }

  public boolean isActedAsDelegate() {
    return actedAsDelegate;
  }

  public void setActedAsDelegate(boolean actedAsDelegate) {
    this.actedAsDelegate = actedAsDelegate;
  }

  public Decision getDecision() {
    return decision;
  }

  public void setDecision(Decision decision) {
    this.decision = decision;
  }

  public String getComment() {
    return comment;
  }

  public void setComment(String comment) {
    this.comment = comment;
  }

  public Instant getDecidedAt() {
    return decidedAt;
  }

  public void setDecidedAt(Instant decidedAt) {
    this.decidedAt = decidedAt;
  }

  public boolean isAddedByRiskRaise() {
    return addedByRiskRaise;
  }

  public void setAddedByRiskRaise(boolean addedByRiskRaise) {
    this.addedByRiskRaise = addedByRiskRaise;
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
}
