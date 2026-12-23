package com.frontline.tickets.apitest.support;

/** Environment settings. Nothing about a specific environment belongs in the tests. */
final class TestSettings {

    private TestSettings() {
    }

    /** Address of the API under test. The default avoids port 8080, where a development API usually runs. */
    static String baseUrl() {
        String address = System.getProperty("api.baseUrl", System.getenv("API_BASE_URL"));
        return address == null || address.isBlank() ? "http://localhost:8081" : address;
    }
}
