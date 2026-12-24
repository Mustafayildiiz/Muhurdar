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

/** Time-bounded permission assignment granted to a user (R11). */
@Entity
@Table(name = "user_permissions")
public class UserPermission {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false)
  private User user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "permission_id", nullable = false)
  private Permission permission;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "granted_by_change_id")
  private Change grantedByChange;

  @Column(name = "valid_until", nullable = false)
  private Instant validUntil;

  @Column(name = "revoked_at")
  private Instant revokedAt;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "revoked_by_change_id")
  private Change revokedByChange;

  /** When the scheduled job recorded the end; {@link #validUntil} alone decides about its use. */
  @Column(name = "expired_at")
  private Instant expiredAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  public UserPermission() {}

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public User getUser() {
    return user;
  }

  public void setUser(User user) {
    this.user = user;
  }

  public Permission getPermission() {
    return permission;
  }

  public void setPermission(Permission permission) {
    this.permission = permission;
  }

  public Change getGrantedByChange() {
    return grantedByChange;
  }

  public void setGrantedByChange(Change grantedByChange) {
    this.grantedByChange = grantedByChange;
  }

  public Instant getValidUntil() {
    return validUntil;
  }

  public void setValidUntil(Instant validUntil) {
    this.validUntil = validUntil;
  }

  public Instant getRevokedAt() {
    return revokedAt;
  }

  public void setRevokedAt(Instant revokedAt) {
    this.revokedAt = revokedAt;
  }

  public Change getRevokedByChange() {
    return revokedByChange;
  }

  public void setRevokedByChange(Change revokedByChange) {
    this.revokedByChange = revokedByChange;
  }

  public Instant getExpiredAt() {
    return expiredAt;
  }

  public void setExpiredAt(Instant expiredAt) {
    this.expiredAt = expiredAt;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(Instant createdAt) {
    this.createdAt = createdAt;
  }
}
