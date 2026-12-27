package com.pennypilot;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import javax.sql.DataSource;
import static org.junit.jupiter.api.Assertions.*;
class PennypilotBackendApplicationTests extends MySqlIntegrationTest {
    @Autowired DataSource dataSource;
    @Test void contextUsesOnlyIsolatedTestDatabase() throws Exception {
        try (var c = dataSource.getConnection()) { assertEquals("pennypilot_test", c.getCatalog()); }
    }
}
