package com.pennypilot.config;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
class WebOriginsTests {
    @Test void hostedOriginsAreExplicitAndLocalOriginsRemainOptIn() {
        assertTrue(WebOrigins.allowed(false,"").isEmpty());
        assertEquals(2,WebOrigins.allowed(true,"").size());
        assertEquals("https://app.example.invalid",WebOrigins.allowed(false,"https://app.example.invalid").getFirst());
        for(String origin:new String[]{"*","https://*.example.invalid","http://app.example.invalid","https://app.example.invalid/","https://user:password@app.example.invalid"})
            assertThrows(IllegalArgumentException.class,()->WebOrigins.allowed(false,origin));
    }
}
