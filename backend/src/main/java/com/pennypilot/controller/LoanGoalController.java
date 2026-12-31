package com.pennypilot.controller;

import com.pennypilot.service.LoanGoalService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api")
public class LoanGoalController {
    private final LoanGoalService service;
    public LoanGoalController(LoanGoalService service) { this.service=service; }
    private static long user(Authentication auth) { return (Long)auth.getPrincipal(); }

    @GetMapping("/loans")
    public List<LoanGoalService.Loan> loans(Authentication auth) { return service.loans(user(auth)); }
    @PostMapping("/loans")
    public java.util.Map<String,Long> open(@RequestBody LoanGoalService.OpenLoan request,Authentication auth) {
        return java.util.Map.of("id",service.open(user(auth),request));
    }
    @PostMapping("/loans/{id}/repay")
    public java.util.Map<String,Long> repay(@PathVariable long id,@RequestBody LoanGoalService.RepayLoan request,Authentication auth) {
        return java.util.Map.of("id",service.repay(user(auth),id,request));
    }
    @PostMapping("/loans/{id}/interest")
    public java.util.Map<String,Long> interest(@PathVariable long id,@RequestBody LoanGoalService.RepayLoan request,Authentication auth) {
        return java.util.Map.of("id",service.interest(user(auth),id,request));
    }
    @PostMapping("/loans/{id}/events/{eventId}/reverse")
    public java.util.Map<String,Long> reverse(@PathVariable long id,@PathVariable long eventId,
            @RequestBody LoanGoalService.ReverseLoanEvent request,Authentication auth) {
        return java.util.Map.of("id",service.reverse(user(auth),id,eventId,request));
    }
    @PostMapping("/loans/{id}/cancel-opening")
    public java.util.Map<String,Long> cancelOpening(@PathVariable long id,
            @RequestBody LoanGoalService.ReverseLoanEvent request,Authentication auth) {
        return java.util.Map.of("id",service.cancelOpening(user(auth),id,request));
    }
    @PostMapping("/loans/{id}/correct-opening")
    public java.util.Map<String,Long> correctOpening(@PathVariable long id,
            @RequestBody LoanGoalService.CorrectOpening request,Authentication auth) {
        return java.util.Map.of("id",service.correctOpening(user(auth),id,request));
    }
    @GetMapping("/loans/{id}/events")
    public List<LoanGoalService.LoanEvent> events(@PathVariable long id,Authentication auth) {
        return service.events(user(auth),id);
    }
    @GetMapping("/goals")
    public List<LoanGoalService.Goal> goals(Authentication auth) { return service.goals(user(auth)); }
    @PostMapping("/goals")
    public java.util.Map<String,Long> createGoal(@RequestBody LoanGoalService.SaveGoal request,Authentication auth) {
        return java.util.Map.of("id",service.saveGoal(user(auth),null,request));
    }
    @PatchMapping("/goals/{id}")
    public java.util.Map<String,Long> updateGoal(@PathVariable long id,@RequestBody LoanGoalService.SaveGoal request,Authentication auth) {
        return java.util.Map.of("id",service.saveGoal(user(auth),id,request));
    }
    @PostMapping("/goals/{id}/archive")
    public void archiveGoal(@PathVariable long id,Authentication auth) { service.archiveGoal(user(auth),id,true); }
    @PostMapping("/goals/{id}/restore")
    public void restoreGoal(@PathVariable long id,Authentication auth) { service.archiveGoal(user(auth),id,false); }
}
