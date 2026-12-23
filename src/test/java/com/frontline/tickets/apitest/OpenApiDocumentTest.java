package com.frontline.tickets.apitest;

import static com.frontline.tickets.apitest.support.ApiRequests.OPENAPI_DOCUMENT;
import static com.frontline.tickets.apitest.support.ApiRequests.request;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Detects changes to the OpenAPI document, on which this suite is based.
 *
 * <p>Removing or changing something breaks clients, so it fails. Adding something does not, so it is only
 * attached to the report, as a reminder that it has no tests yet.
 */
@DisplayName("OpenAPI document")
class OpenApiDocumentTest {

    /** Every operation and its documented statuses. The names of path parameters do not matter. */
    private static final Set<String> COVERED = Set.of(
            "GET /api/events 200",
            "POST /api/events 201", "POST /api/events 400",
            "GET /api/events/{} 200", "GET /api/events/{} 400", "GET /api/events/{} 404",
            "PUT /api/events/{} 200", "PUT /api/events/{} 400", "PUT /api/events/{} 404",
            "DELETE /api/events/{} 204", "DELETE /api/events/{} 400", "DELETE /api/events/{} 404",
            "GET /api/events/{}/ticket-types 200", "GET /api/events/{}/ticket-types 400",
            "GET /api/events/{}/ticket-types 404",
            "POST /api/events/{}/ticket-types 201", "POST /api/events/{}/ticket-types 400",
            "POST /api/events/{}/ticket-types 404",
            "GET /api/events/{}/ticket-types/{} 200", "GET /api/events/{}/ticket-types/{} 400",
            "GET /api/events/{}/ticket-types/{} 404",
            "PUT /api/events/{}/ticket-types/{} 200", "PUT /api/events/{}/ticket-types/{} 400",
            "PUT /api/events/{}/ticket-types/{} 404",
            "DELETE /api/events/{}/ticket-types/{} 204", "DELETE /api/events/{}/ticket-types/{} 400",
            "DELETE /api/events/{}/ticket-types/{} 404",
            "POST /api/events/{}/ticket-types/{}/claims 201", "POST /api/events/{}/ticket-types/{}/claims 400",
            "POST /api/events/{}/ticket-types/{}/claims 404", "POST /api/events/{}/ticket-types/{}/claims 409",
            "GET /api/claims/{} 200", "GET /api/claims/{} 400", "GET /api/claims/{} 404");

    @Test
    @DisplayName("OA-01 Every operation and status covered by the tests is still documented")
    @Description("The website and these tests rely on the documented operations. Removing one must not go "
            + "unnoticed.")
    void documentsEveryOperation() {
        Set<String> documented = new TreeSet<>();
        openApiDocument().path("paths").properties().forEach(path ->
                path.getValue().properties().forEach(operation ->
                        operation.getValue().path("responses").fieldNames().forEachRemaining(status ->
                                documented.add(operation.getKey().toUpperCase() + " "
                                        + path.getKey().replaceAll("\\{\\w+}", "{}") + " " + status))));

        assertNothingRemoved(COVERED, documented);
    }

    @ParameterizedTest(name = "OA-02 Every {0} field is still documented with the same type")
    @CsvSource({
            "event, EventResponse",
            "ticket-type, TicketTypeResponse",
            "claim, ClaimResponse",
            "api-error, ApiError"})
    @DisplayName("OA-02 Every response field is still documented")
    @Description("Clients read these fields by name, so removing, renaming or retyping one must not go "
            + "unnoticed.")
    void documentsEveryResponseField(String testSchema, String documentedSchema) throws IOException {
        JsonNode documented = openApiDocument().path("components").path("schemas").path(documentedSchema);

        assertNothingRemoved(fieldsOf(readTestSchema(testSchema)), fieldsOf(documented));
    }

    private static JsonNode openApiDocument() {
        return request().when().get(OPENAPI_DOCUMENT).then().statusCode(200).extract().as(JsonNode.class);
    }

    private static JsonNode readTestSchema(String name) throws IOException {
        try (InputStream file = OpenApiDocumentTest.class.getResourceAsStream("/schemas/" + name + ".json")) {
            return new ObjectMapper().readTree(file);
        }
    }

    private static Set<String> fieldsOf(JsonNode schema) {
        Set<String> fields = new TreeSet<>();
        schema.path("properties").properties().forEach(field ->
                fields.add(field.getKey() + ": " + field.getValue().path("type").asText()));
        return fields;
    }

    private static void assertNothingRemoved(Set<String> covered, Set<String> documented) {
        Set<String> added = new TreeSet<>(documented);
        added.removeAll(covered);
        if (!added.isEmpty()) {
            Allure.attachment("New in the OpenAPI document, without tests", String.join("\n", added));
        }

        Set<String> removed = new TreeSet<>(covered);
        removed.removeAll(documented);
        assertThat("no longer in the OpenAPI document", removed, empty());
    }
}
