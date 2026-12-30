package com.pennypilot.controller;
import com.pennypilot.service.RecurringService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/recurring")
public class RecurringController {
    private final RecurringService service;
    public RecurringController(RecurringService service) {this.service=service;}
    @GetMapping public List<RecurringService.Plan> list(Authentication auth) {
        return service.list((Long)auth.getPrincipal());
    }
    @PostMapping public RecurringService.Plan create(Authentication auth,@Valid @RequestBody RecurringService.Input input) {
        return service.create((Long)auth.getPrincipal(),input);
    }
    @PutMapping("/{id}") public RecurringService.Plan edit(Authentication auth,@PathVariable long id,
                                                           @Valid @RequestBody RecurringService.EditInput input) {
        return service.edit((Long)auth.getPrincipal(),id,input);
    }
    public record Successor(@NotNull @Min(0) Integer expectedRevision,@Valid @NotNull RecurringService.Input plan) {}
    @PostMapping("/{id}/successor") public RecurringService.Plan succeed(Authentication auth,@PathVariable long id,
                                                               @Valid @RequestBody Successor input) {
        return service.succeed((Long)auth.getPrincipal(),id,input.expectedRevision(),input.plan());
    }
    public record Pause(@NotNull Boolean paused) {}
    @PatchMapping("/{id}") public RecurringService.Plan pause(Authentication auth,@PathVariable long id,@Valid @RequestBody Pause input) {
        return service.pause((Long)auth.getPrincipal(),id,input.paused());
    }
    @GetMapping("/{id}/history") public List<RecurringService.Occurrence> history(Authentication auth,@PathVariable long id) {
        return service.history((Long)auth.getPrincipal(),id);
    }
    public record Action(@NotNull LocalDate date,@NotNull @Pattern(regexp="RECORD|SKIP") String action) {}
    @PostMapping("/{id}/occurrences") public RecurringService.Occurrence act(Authentication auth,@PathVariable long id,@Valid @RequestBody Action input) {
        return service.act((Long)auth.getPrincipal(),id,input.date(),input.action());
    }
}
