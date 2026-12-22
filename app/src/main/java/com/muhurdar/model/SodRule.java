package com.muhurdar.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/** Segregation of duties rule forbidding a user from holding two conflicting permissions (R8). */
@Entity
@Table(name = "sod_rules")
public class SodRule {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "permission_a_id", nullable = false)
  private Permission permissionA;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "permission_b_id", nullable = false)
  private Permission permissionB;

  @Column(nullable = false, columnDefinition = "text")
  private String description;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  public SodRule() {}

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public Permission getPermissionA() {
    return permissionA;
  }

  public void setPermissionA(Permission permissionA) {
    this.permissionA = permissionA;
  }

  public Permission getPermissionB() {
    return permissionB;
  }

  public void setPermissionB(Permission permissionB) {
    this.permissionB = permissionB;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(Instant createdAt) {
    this.createdAt = createdAt;
  }
}
