package com.muhurdar.web;

import com.muhurdar.api.CsvDownload;
import com.muhurdar.dto.ReportDetails;
import com.muhurdar.model.Outcome;
import com.muhurdar.service.ReportService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;

/** Numbers about the records of a period, and the records themselves as a file. */
@Controller
@RequestMapping("/reports")
public class ReportPageController {

  private static final double HOURS_PER_DAY = 24;

  /**
   * The numbers at the top of the page; null where there is nothing to calculate from.
   *
   * @param approvalTime in the unit of the page
   */
  public record KeyFigures(
      Double approvalTime,
      Double rejectionRate,
      long rejections,
      long decisions,
      long finished,
      Double successRate,
      long successes) {}

  private final ReportService reportService;
  private final Clock clock;

  public ReportPageController(ReportService reportService, Clock clock) {
    this.reportService = reportService;
    this.clock = clock;
  }

  @GetMapping
  public String overview(@ModelAttribute("requested") ReportPeriod requested, Model model) {
    ReportPeriod period = requested.withDefaults(LocalDate.now(clock));
    ReportDetails details = reportService.details(period.from(), period.to());
    Double hours = details.summary().avgApprovalHours();
    boolean inDays = hours != null && hours >= HOURS_PER_DAY;
    model.addAttribute("period", period);
    model.addAttribute("inDays", inDays);
    model.addAttribute("figures", figuresOf(details, inDays));
    model.addAttribute("bars", ReportCharts.bars(details.summary().outcomeCounts()));
    model.addAttribute("trend", ReportCharts.trend(details.approvalTrend(), inDays));
    return "reports";
  }

  /** The file behind the button: the API asks for a password instead of the session. */
  @GetMapping("/changes.csv")
  public ResponseEntity<String> download(
      @ModelAttribute("requested") ReportPeriod requested, Locale locale) {
    ReportPeriod period = requested.withDefaults(LocalDate.now(clock));
    return CsvDownload.of(
        "changes_" + period.from() + "_" + period.to() + ".csv",
        reportService.changesCsv(period.from(), period.to(), locale));
  }

  static KeyFigures figuresOf(ReportDetails details, boolean inDays) {
    Double hours = details.summary().avgApprovalHours();
    Map<Outcome, Long> outcomes = details.summary().outcomeCounts();
    long finished = outcomes.values().stream().mapToLong(Long::longValue).sum();
    long successes = outcomes.get(Outcome.SUCCESS);
    return new KeyFigures(
        inDays ? Double.valueOf(hours / HOURS_PER_DAY) : hours,
        details.summary().rejectionRate(),
        details.rejections(),
        details.approvals() + details.rejections(),
        finished,
        finished == 0 ? null : (double) successes / finished,
        successes);
  }
}
