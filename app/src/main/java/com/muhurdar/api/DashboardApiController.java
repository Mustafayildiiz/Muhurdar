package com.muhurdar.api;

import com.muhurdar.dto.DashboardResponse;
import com.muhurdar.service.DashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Summary of the work of the signed-in user (docs/11-api-contract.md). */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardApiController {

  private final DashboardService dashboardService;

  public DashboardApiController(DashboardService dashboardService) {
    this.dashboardService = dashboardService;
  }

  @GetMapping
  public DashboardResponse overview() {
    return dashboardService.overview();
  }
}
