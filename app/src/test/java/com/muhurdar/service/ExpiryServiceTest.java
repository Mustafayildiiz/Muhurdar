package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.job.ExpiryJob;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Delegation;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.DelegationRepository;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.support.CronExpression;

class ExpiryServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");

  private final UserPermissionRepository userPermissionRepository =
      mock(UserPermissionRepository.class);
  private final DelegationRepository delegationRepository = mock(DelegationRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ExpiryService service =
      new ExpiryService(
          userPermissionRepository, delegationRepository, auditService, new MutableClock(NOW));

  @Test
  @Tag("R7")
  @Tag("R10")
  void expiredRowsAreMarkedAndRecordedAsWorkOfTheSystem() {
    UserPermission permission = new UserPermission();
    permission.setId(5L);
    Delegation delegation = new Delegation();
    delegation.setId(6L);
    when(userPermissionRepository.findUnrecordedExpired(NOW)).thenReturn(List.of(permission));
    when(delegationRepository.findUnrecordedExpired(NOW)).thenReturn(List.of(delegation));

    new ExpiryJob(service).run();

    assertEquals(NOW, permission.getExpiredAt());
    assertNull(permission.getRevokedAt(), "expired is not revoked");
    assertEquals(NOW, delegation.getClosedAt());
    verify(auditService)
        .recordSystem(
            AuditAction.PERMISSION_EXPIRED,
            "USER_PERMISSION",
            5L,
            null,
            Map.of("userPermissionId", 5L));
    verify(auditService).recordSystem(AuditAction.DELEGATION_EXPIRED, "DELEGATION", 6L, null, null);
    verifyNoMoreInteractions(auditService);
  }

  @Test
  @Tag("R7")
  @Tag("R10")
  void nothingIsRecordedWhenNothingHasExpired() {
    when(userPermissionRepository.findUnrecordedExpired(any())).thenReturn(List.of());
    when(delegationRepository.findUnrecordedExpired(any())).thenReturn(List.of());

    service.closeExpired();

    verifyNoInteractions(auditService);
  }

  /** The test profile turns the job off, so nothing else would notice a wrong expression. */
  @Test
  void jobRunsOnceAnHour() {
    YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ClassPathResource("application.yml"));
    CronExpression cron =
        CronExpression.parse(yaml.getObject().getProperty("muhurdar.jobs.expiry-cron"));

    LocalDateTime first = cron.next(LocalDateTime.of(2026, 12, 24, 9, 30));

    assertEquals(LocalDateTime.of(2026, 12, 24, 10, 0), first);
    assertEquals(LocalDateTime.of(2026, 12, 24, 11, 0), cron.next(first));
  }
}
