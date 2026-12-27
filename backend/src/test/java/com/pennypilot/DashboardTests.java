package com.pennypilot;

import com.pennypilot.entity.Account;
import com.pennypilot.entity.AccountType;
import com.pennypilot.entity.User;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.security.JwtService;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@TestPropertySource(properties = "app.lesson.web=true")
class DashboardTests extends MySqlIntegrationTest {
    @Value("${local.server.port}") int port;
    @Autowired UserRepository users;
    @Autowired AccountRepository accounts;
    @Autowired JwtService jwt;
    final HttpClient http = HttpClient.newHttpClient();
    final JsonMapper json = JsonMapper.builder().build();

    HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/" + path));
    }

    HttpResponse<String> send(HttpRequest.Builder req) throws Exception {
        return http.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    User user() {
        return users.save(new User("Student", UUID.randomUUID()+"@example.invalid", "unused"));
    }

    long account(User owner, String name, String amount, boolean archived) {
        Account a = new Account();
        a.setUser(owner);
        a.setType(AccountType.BANK);
        a.setName(name);
        a.setBalance(new BigDecimal(amount));
        a.setArchived(archived);
        return accounts.save(a).getId();
    }

    JsonNode snapshot(String auth) throws Exception {
        var response = send(request("dashboard").header("Authorization", auth));
        assertEquals(200, response.statusCode());
        return json.readTree(response.body());
    }

    @Test void totalsAndActivityBelongOnlyToTheSignedInUser() throws Exception {
        assertEquals(401, send(request("dashboard")).statusCode());
        var owner = user();
        var other = user();
        var auth = "Bearer " + jwt.generateToken(owner.getId());
        var second = "Bearer " + jwt.generateToken(other.getId());
        assertEquals("0.00", snapshot(second).get("total").asText());
        long from = account(owner, "Bank", "6174.50", false);
        long to = account(owner, "Wallet", "500", false);
        account(owner, "Closed", "0", true);
        account(other, "Private", "99999999999999999.99", false);
        String transfer = """
                {"type":"TRANSFER","sourceAccountId":"%d","destinationAccountId":"%d",
                 "description":"ATM","amount":"200.00","clientRequestId":"%s"}
                """.formatted(from, to, UUID.randomUUID());
        for (int i = 0; i < 2; i++) {
            assertEquals(201, send(request("transactions").header("Authorization", auth)
                    .header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(transfer))).statusCode());
        }
        var home = snapshot(auth);
        assertEquals("6674.50", home.get("total").asText());
        assertEquals(2, home.get("accounts").size());
        assertEquals("5974.50", home.get("accounts").get(0).get("balance").asText());
        assertEquals("700.00", home.get("accounts").get(1).get("balance").asText());
        assertEquals(1, home.get("recent").size());
        assertEquals("200.00", home.get("recent").get(0).get("amount").asText());
        assertEquals("99999999999999999.99", snapshot(second).get("total").asText());
        assertTrue(snapshot(second).get("recent").isEmpty());
    }

    @Test void onlyTheLocalWebPreviewMayPreflight() throws Exception {
        for (String origin : new String[]{"http://localhost:8081", "https://example.invalid"}) {
            var result = send(request("dashboard").header("Origin", origin)
                    .header("Access-Control-Request-Method", "GET")
                    .header("Access-Control-Request-Headers", "authorization")
                    .method("OPTIONS", HttpRequest.BodyPublishers.noBody()));
            assertEquals(origin.startsWith("http:") ? 200 : 403, result.statusCode());
        }
    }
}
