# Lesson 2 · Follow a ₹200 transfer

**Start with a prediction.** You have ₹6,174.50 in the bank and ₹500 in cash. What should the app show after you withdraw another ₹200? Which values can change and which must stay the same?

[Start the local lesson](../README.md) and sign in. Choose **Transfer**, enter **ATM** and **200**, select **From Bank** and **To Cash**, then save. The dashboard should show ₹5,974.50 in the bank, ₹700 in cash and ₹6,674.50 combined.

## 1. How the server starts

Open [pom.xml](../backend/pom.xml). A Maven project uses this file to describe what to build and which libraries to bring in. Find the Java version, then look for these dependencies.

| Dependency | Job in this lesson |
| --- | --- |
| spring-boot-starter-webmvc | Routes HTTP requests to Java methods and writes JSON responses. |
| spring-boot-starter-security | Checks access to protected routes. |
| spring-boot-starter-data-jpa | Lets Java repositories read and update database rows. |
| mysql-connector-j | Connects Java to MySQL. |
| spring-boot-starter-flyway | Applies the versioned schema files when enabled by the disposable launcher. |

The Maven wrapper, **mvnw**, runs the Maven version specified by this project. The launcher uses the package goal to produce an executable JAR. The verify goal also runs the automated tests when configured with a test database.

Open [PennypilotBackendApplication.java](../backend/src/main/java/com/pennypilot/PennypilotBackendApplication.java). Java starts at main. SpringApplication.run creates the application context and starts the web server. The annotation @SpringBootApplication tells Spring to locate components inside com.pennypilot and its subpackages and configure the libraries available in this project. The explicit exclusion leaves the default generated user out of this app.

## 2. What the phone sends

[Connected.js](../mobile/Connected.js) collects the amount and account selections. [money.js](../mobile/money.js) validates the fields and gives the amount two decimal places. [api.js](../mobile/api.js) sends a POST to /api/transactions using the session token from sign-in. A sample request body looks like this. Account IDs come from your dashboard and will vary.

```json
{
  "type": "TRANSFER",
  "description": "ATM",
  "amount": "200.00",
  "sourceAccountId": "1",
  "destinationAccountId": "2",
  "clientRequestId": "7f63b98c-40d7-42c2-96ac-de4f77953250"
}
```

The amount represents rupees. The Lesson 1 example stored 20,000 paise for the same withdrawal. A decimal string lets Java receive 200.00 directly as BigDecimal. Multiplying by 100 again would record a ₹20,000 withdrawal.

## 3. What the server checks

1. [JwtAuthenticationFilter](../backend/src/main/java/com/pennypilot/security/JwtAuthenticationFilter.java) checks the bearer token and session. The authenticated user ID comes from that check.
2. [TransactionController](../backend/src/main/java/com/pennypilot/controller/TransactionController.java) receives the request, validates it and passes it to the service with the user ID.
3. [TransactionService](../backend/src/main/java/com/pennypilot/service/TransactionService.java) checks the request ID and the two accounts. Find the TRANSFER branch. Why does it lock the accounts in the same ID order even when the money travels in the opposite direction?
4. The service subtracts ₹200 from the source and adds ₹200 to the destination. The @Transactional boundary lets both changes and the transaction record commit together. A failure rolls the work back.
5. React Native requests GET /api/dashboard. [DashboardController](../backend/src/main/java/com/pennypilot/controller/DashboardController.java) sends the signed-in ID to [DashboardService](../backend/src/main/java/com/pennypilot/service/DashboardService.java). It sums the active balances and returns recent activity. React updates its state and redraws the screen.

A transfer is already reflected in both balances. Adding the transfer amount to the total would count it twice. Using a consistent order when locking the accounts reduces the chance of two requests waiting on each other.

## 4. Your exercise

After the ATM withdrawal, record **Tea** as a ₹74.50 expense from Bank. Then record ₹1,000 of **Freelance income** into Bank. Predict the new balance before pressing Refresh.

<details>
<summary>Check your answer</summary>

| Step | Bank | Cash | Total |
| --- | ---: | ---: | ---: |
| Start | ₹6,174.50 | ₹500 | ₹6,674.50 |
| ATM | ₹5,974.50 | ₹700 | ₹6,674.50 |
| Tea | ₹5,900 | ₹700 | ₹6,600 |
| Freelance income | ₹6,900 | ₹700 | ₹7,600 |

Including the sample entries, total income is ₹3,500 and spending is ₹900. Opening money plus income minus spending gives ₹5,000 + ₹3,500 − ₹900 = ₹7,600.

</details>

## 5. Try one small code change

In [DashboardTests](../backend/src/test/java/com/pennypilot/DashboardTests.java), find the test that sends the same transfer twice. Add an assertion checking that the first recent transaction has the description ATM. Run the isolated test suite from the README. Then change your expected description to a different word, observe the failure and restore the correct assertion.

For a second experiment, run [the lost-response check](../mobile/tests/lesson-smoke.cjs) with the launcher open. It discards a successful response, retries the identical request, checks that only one expense exists and verifies logout. Think about what would happen if the retry created a new request ID.
