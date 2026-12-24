package com.frontline.tickets.apitest.support;

import java.util.ResourceBundle;

/** Environment settings. Nothing about a specific environment belongs in the tests. */
final class TestSettings {

    /** The defaults in src/test/resources/api-test.properties. */
    private static final ResourceBundle DEFAULTS = ResourceBundle.getBundle("api-test");

    private TestSettings() {
    }

    /** Address of the API under test: API_BASE_URL if it is set, otherwise the default. */
    static String baseUrl() {
        String address = System.getenv("API_BASE_URL");
        return address == null || address.isBlank() ? DEFAULTS.getString("api.baseUrl") : address;
    }
}
