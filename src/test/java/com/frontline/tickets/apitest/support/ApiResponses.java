package com.frontline.tickets.apitest.support;

import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.ResponseSpecification;
import java.util.List;

/**
 * Checks shared by many tests. The schemas require and type-check every field the contract promises
 * and allow others, so a new field in a response does not break a test.
 */
public final class ApiResponses {

    private static final List<String> CLAIM_FIELDS = List.of("id", "ticketReference", "status", "eventId", "eventName",
            "ticketTypeId", "ticketTypeName", "price", "buyerName", "buyerEmail", "claimedAt");

    private ApiResponses() {
    }

    public static ResponseSpecification event(int status) {
        return json(status, "event").build();
    }

    public static ResponseSpecification ticketType(int status) {
        return json(status, "ticket-type").build();
    }

    public static ResponseSpecification claim(int status) {
        return json(status, "claim").build();
    }

    public static ResponseSpecification eventList() {
        return json(200, "events").build();
    }

    public static ResponseSpecification ticketTypeList() {
        return json(200, "ticket-types").build();
    }

    public static ResponseSpecification noContent() {
        return new ResponseSpecBuilder().expectStatusCode(204).expectBody(blankOrNullString()).build();
    }

    /** A new claim: 201 with a Location for that claim, and not marked as a replay. */
    public static ResponseSpecification newClaim() {
        return json(201, "claim").expectHeader(ApiRequests.IDEMPOTENT_REPLAYED, nullValue(String.class)).build();
    }

    /** A retry of an earlier claim: every documented value and the Location are those of the original. */
    public static ResponseSpecification replayOf(Response original) {
        return sameClaim(json(201, "claim"), original)
                .expectHeader("Location", equalTo(original.header("Location")))
                .expectHeader(ApiRequests.IDEMPOTENT_REPLAYED, equalTo("true"))
                .build();
    }

    /** The claim as read back later. */
    public static ResponseSpecification readBackOf(Response original) {
        return sameClaim(json(200, "claim"), original).build();
    }

    public static ResponseSpecification validationError(String... invalidFields) {
        return apiError(400, "Bad Request", "Invalid request")
                .expectBody("fields*.key", containsInAnyOrder(invalidFields)).build();
    }

    public static ResponseSpecification malformedClaim() {
        return apiErrorWithoutFields(400, "Bad Request", "Malformed request body");
    }

    public static ResponseSpecification notFound() {
        return apiErrorWithoutFields(404, "Not Found", "not found");
    }

    public static ResponseSpecification soldOut() {
        return conflict("sold out");
    }

    /** 409 has several causes, so the message must show the expected one. */
    public static ResponseSpecification conflict(String messagePart) {
        return apiErrorWithoutFields(409, "Conflict", messagePart);
    }

    /** Spring Boot's default error body, used for unreadable event and ticket type requests (contract gap G2). */
    public static ResponseSpecification basicError(String path) {
        return json(400, "basic-error")
                .expectBody("status", equalTo(400))
                .expectBody("error", equalTo("Bad Request"))
                .expectBody("path", equalTo(path))
                .build();
    }

    private static ResponseSpecification apiErrorWithoutFields(int status, String error, String messagePart) {
        return apiError(status, error, messagePart).expectBody("fields", anEmptyMap()).build();
    }

    private static ResponseSpecBuilder apiError(int status, String error, String messagePart) {
        return json(status, "api-error")
                .expectHeader("Location", nullValue(String.class))
                .expectBody("status", equalTo(status))
                .expectBody("error", equalTo(error))
                .expectBody("message", containsString(messagePart));
    }

    private static ResponseSpecBuilder sameClaim(ResponseSpecBuilder response, Response original) {
        CLAIM_FIELDS.forEach(field -> response.expectBody(field, equalTo(original.path(field))));
        return response;
    }

    private static ResponseSpecBuilder json(int status, String schema) {
        return new ResponseSpecBuilder()
                .expectStatusCode(status)
                .expectContentType(ContentType.JSON)
                .expectBody(matchesJsonSchemaInClasspath("schemas/" + schema + ".json"));
    }
}
