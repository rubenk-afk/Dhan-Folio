
package com.pennypilot.controller;

import com.pennypilot.dto.MonthlySummaryResponse;
import com.pennypilot.service.AnalyticsService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.pennypilot.dto.CategoryExpenseResponse;
import java.util.List;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import com.pennypilot.dto.MonthlyTrendResponse;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/report")
    public AnalyticsService.MonthlyReport report(@RequestParam int year, @RequestParam int month, Authentication auth) {
        return analyticsService.report((Long) auth.getPrincipal(), year, month);
    }

    @GetMapping("/summary")
    public ResponseEntity<MonthlySummaryResponse> getMonthlySummary(
            @RequestParam int year,
            @RequestParam int month,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        MonthlySummaryResponse summary =
                analyticsService.getMonthlySummary(
                        userId,
                        year,
                        month
                );

        return ResponseEntity.ok(summary);
    }

    @GetMapping("/categories")
    public ResponseEntity<List<CategoryExpenseResponse>> getCategoryExpenses(
            @RequestParam int year,
            @RequestParam int month,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        List<CategoryExpenseResponse> expenses =
                analyticsService.getCategoryExpenses(
                        userId,
                        year,
                        month
                );

        return ResponseEntity.ok(expenses);
    }

    @GetMapping("/trends")
    public ResponseEntity<List<MonthlyTrendResponse>> getMonthlyTrends(
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam(defaultValue = "6") int months,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        List<MonthlyTrendResponse> trends =
                analyticsService.getMonthlyTrends(
                        userId,
                        year,
                        month,
                        months
                );

        return ResponseEntity.ok(trends);
    }

    @GetMapping("/range")
    public AnalyticsService.RangeAnalytics range(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate through, Authentication auth) {
        return analyticsService.range((Long) auth.getPrincipal(), from, through);
    }

    @GetMapping("/periods")
    public List<AnalyticsService.Period> periods(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate through,
                                                @RequestParam(defaultValue = "false") boolean weekly, Authentication auth) {
        return analyticsService.periods((Long) auth.getPrincipal(), from, through, weekly);
    }

    @GetMapping("/breakdowns")
    public AnalyticsService.Breakdowns breakdowns(@RequestParam int year, @RequestParam int month, Authentication auth) {
        return analyticsService.breakdowns((Long) auth.getPrincipal(), year, month);
    }
}
