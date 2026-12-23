package com.frontline.tickets.apitest.support;

import io.qameta.allure.restassured.AllureRestAssured;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.common.config.NumberReturnType;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.JsonConfig;
import io.restassured.config.LogConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.http.ContentType;
import io.restassured.http.Method;
import io.restassured.specification.RequestSpecification;
import java.time.Duration;

/** The API's paths, and the settings every request shares. */
public final class ApiRequests {

    public static final String EVENTS = "/api/events";
    public static final String EVENT = "/api/events/{eventId}";
    public static final String TICKET_TYPES = "/api/events/{eventId}/ticket-types";
    public static final String TICKET_TYPE = "/api/events/{eventId}/ticket-types/{ticketTypeId}";
    public static final String CLAIMS = "/api/events/{eventId}/ticket-types/{ticketTypeId}/claims";
    public static final String CLAIM = "/api/claims/{claimId}";

    public static final String OPENAPI_DOCUMENT = "/v3/api-docs";

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    // Time limits stop an unresponsive API from hanging the pipeline.
    private static final RestAssuredConfig CONFIG = RestAssuredConfig.config()
            .httpClient(HttpClientConfig.httpClientConfig()
                    .connectTimeout(Duration.ofSeconds(5))
                    .readTimeout(Duration.ofSeconds(30)))
            // Prices are read as BigDecimal, so they are compared exactly.
            .jsonConfig(JsonConfig.jsonConfig().numberReturnType(NumberReturnType.BIG_DECIMAL))
            .logConfig(LogConfig.logConfig().enableLoggingOfRequestAndResponseIfValidationFails());

    private ApiRequests() {
    }

    /** Starts a request whose details are recorded in the Allure report. */
    public static RequestSpecification request() {
        return unrecordedRequest().filter(new AllureRestAssured());
    }

    /** For tests that run with several methods: only POST and PUT send the body. */
    public static RequestSpecification requestFor(Method method, Object body) {
        return method == Method.POST || method == Method.PUT ? request().body(body) : request();
    }

    /** For cleanup, and for other threads, where Allure cannot link a request to its test. */
    static RequestSpecification unrecordedRequest() {
        return RestAssured.given().spec(new RequestSpecBuilder()
                .setConfig(CONFIG)
                .setBaseUri(TestSettings.baseUrl())
                .setContentType(ContentType.JSON)
                .setAccept(ContentType.JSON)
                .build());
    }
}
