package com.pennypilot.service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.server.ResponseStatusException;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name="app.recurring.enabled",havingValue="true")
public class RecurringRunner {
    private final RecurringService service;
    public RecurringRunner(RecurringService service) {this.service=service;}
    @Scheduled(initialDelay=5000,fixedDelay=30000)
    public void run() {
        for(var due:service.automaticDue()) {
            try {service.act(due.user(),due.id(),due.date(),"RECORD");}
            catch(ResponseStatusException failure) {service.failed(due);}
        }
    }
}
