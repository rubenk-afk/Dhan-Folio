package com.pennypilot;

import com.pennypilot.entity.Account;
import com.pennypilot.entity.AccountType;
import com.pennypilot.entity.User;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.security.JwtService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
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
        for (String path : new String[]{"dashboard", "fx/valuation-rates", "fx/transfers", "fx/transfers/fees"}) {
            for (String origin : new String[]{"http://localhost:8081", "http://127.0.0.1:8081", "https://example.invalid"}) {
                for (String method : new String[]{"GET", "POST"}) {
                    var result = send(request(path).header("Origin", origin)
                            .header("Access-Control-Request-Method", method)
                            .header("Access-Control-Request-Headers", "authorization,content-type")
                            .method("OPTIONS", HttpRequest.BodyPublishers.noBody()));
                    assertEquals(origin.startsWith("http:") ? 200 : 403, result.statusCode(), path+" "+origin+" "+method);
                }
            }
        }
    }
    @Test void valuationNeedsEveryCurrentManualRateAndKeepsNativeBalances() throws Exception {
        var owner=user();var other=user();
        var auth="Bearer "+jwt.generateToken(owner.getId());
        var foreignAuth="Bearer "+jwt.generateToken(other.getId());
        account(owner,"Bank","100",false);
        Account usd=new Account();usd.setUser(owner);usd.setType(AccountType.BANK);usd.setName("Foreign USD");
        usd.setCurrency("USD");usd.setBalance(new BigDecimal("1.01"));accounts.save(usd);
        Account aed=new Account();aed.setUser(owner);aed.setType(AccountType.BANK);aed.setName("Foreign AED");
        aed.setCurrency("AED");aed.setBalance(new BigDecimal("2.00"));accounts.save(aed);
        var before=snapshot(auth);assertTrue(before.get("total").isNull());
        assertEquals("MISSING",before.get("accounts").get(2).get("valuationStatus").asText());
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Kolkata"));
        UUID oldKey=UUID.randomUUID();
        String old=json.writeValueAsString(java.util.Map.of("requestId",oldKey,"currency","USD",
                "rateDate",today.minusDays(8).toString(),"ledgerPerUnit","80.00"));
        assertEquals(200,send(request("fx/valuation-rates").header("Authorization",auth)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(old))).statusCode());
        var stale=snapshot(auth);assertTrue(stale.get("total").isNull());
        assertEquals("STALE",stale.get("accounts").get(2).get("valuationStatus").asText());
        UUID usdKey=UUID.randomUUID();
        String usdRate=json.writeValueAsString(java.util.Map.of("requestId",usdKey,"currency","USD",
                "rateDate",today.toString(),"ledgerPerUnit","83.123456789012"));
        var usdPost=send(request("fx/valuation-rates").header("Authorization",auth)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(usdRate)));
        assertEquals(200,usdPost.statusCode(),usdPost.body());
        assertEquals(usdPost.body(),send(request("fx/valuation-rates").header("Authorization",auth)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(usdRate))).body());
        assertTrue(snapshot(auth).get("total").isNull()); // AED still has no rate.
        String aedRate=json.writeValueAsString(java.util.Map.of("requestId",UUID.randomUUID(),"currency","AED",
                "rateDate",today.toString(),"ledgerPerUnit","20.00"));
        assertEquals(200,send(request("fx/valuation-rates").header("Authorization",auth)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(aedRate))).statusCode());
        var complete=snapshot(auth);assertEquals("223.95",complete.get("total").asText());
        assertTrue(complete.get("estimated").asBoolean());assertEquals("INR",complete.get("ledgerCurrency").asText());
        assertEquals("1.01",complete.get("accounts").get(2).get("balance").asText());
        assertEquals("83.95",complete.get("accounts").get(2).get("ledgerValue").asText());
        assertEquals(today.toString(),complete.get("accounts").get(2).get("rateDate").asText());
        String corrected=json.writeValueAsString(java.util.Map.of("requestId",UUID.randomUUID(),"currency","USD",
                "rateDate",today.toString(),"ledgerPerUnit","90.00"));
        assertEquals(200,send(request("fx/valuation-rates").header("Authorization",auth)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(corrected))).statusCode());
        assertEquals("230.90",snapshot(auth).get("total").asText());
        assertEquals("1.01",snapshot(auth).get("accounts").get(2).get("balance").asText());
        assertEquals("0.00",snapshot(foreignAuth).get("total").asText());
        assertEquals("[]",send(request("fx/valuation-rates").header("Authorization",foreignAuth)).body());
        String different=json.writeValueAsString(java.util.Map.of("requestId",usdKey,"currency","USD",
                "rateDate",today.toString(),"ledgerPerUnit","90.00"));
        assertEquals(409,send(request("fx/valuation-rates").header("Authorization",auth)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(different))).statusCode());
        String future=json.writeValueAsString(java.util.Map.of("requestId",UUID.randomUUID(),"currency","USD",
                "rateDate",today.plusDays(1).toString(),"ledgerPerUnit","90.00"));
        assertEquals(400,send(request("fx/valuation-rates").header("Authorization",auth)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(future))).statusCode());
    }
}
