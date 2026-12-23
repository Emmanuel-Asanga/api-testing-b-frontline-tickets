package com.frontline.tickets.apitest;

import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPE;
import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPES;
import static com.frontline.tickets.apitest.support.ApiRequests.request;
import static com.frontline.tickets.apitest.support.ApiRequests.requestFor;
import static com.frontline.tickets.apitest.support.TestData.MALFORMED_JSON;
import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;

import com.frontline.tickets.apitest.support.ApiResponses;
import com.frontline.tickets.apitest.support.ApiTestBase;
import com.frontline.tickets.apitest.support.TestData;
import io.restassured.http.Method;
import io.restassured.response.Response;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("Ticket types")
class TicketTypeApiTest extends ApiTestBase {

    @Test
    @DisplayName("TT-01 Only the requested event's ticket types are listed")
    void listsTheTicketTypesOfOneEvent() {
        int event = createEvent();
        int first = createTicketType(event, 10);
        int second = createTicketType(event, 20);
        createTicketType(createEvent(), 30);

        request()
        .when()
                .get(TICKET_TYPES, event)
        .then()
                .spec(ApiResponses.ticketTypeList())
                .body("id", contains(first, second))
                .body("eventId", everyItem(equalTo(event)))
                .body("capacity", contains(10, 20));
    }

    @Test
    @DisplayName("TT-02 A ticket type can be read")
    void readsATicketType() {
        int event = createEvent();
        int id = createTicketType(event, 10);

        request()
        .when()
                .get(TICKET_TYPE, event, id)
        .then()
                .spec(ApiResponses.ticketType(200))
                .body("id", equalTo(id))
                .body("eventId", equalTo(event))
                .body("name", equalTo("Standard"))
                .body("price", comparesEqualTo(new BigDecimal("150.25")))
                .body("capacity", equalTo(10));
    }

    @Test
    @DisplayName("TT-03 A new ticket type is saved and its Location leads to it")
    void createsATicketType() {
        int event = createEvent();

        Response created = request().body(TestData.ticketType(10)).when().post(TICKET_TYPES, event);

        int id = created.then()
                .spec(ApiResponses.ticketType(201))
                .body("eventId", equalTo(event))
                .body("name", equalTo("Standard"))
                .body("price", comparesEqualTo(new BigDecimal("150.25")))
                .body("capacity", equalTo(10))
                .extract().path("id");
        created.then().header("Location", endsWith("/api/events/" + event + "/ticket-types/" + id));

        request()
        .when()
                .get(created.header("Location"))
        .then()
                .spec(ApiResponses.ticketType(200))
                .body("id", equalTo(id))
                .body("eventId", equalTo(event));
    }

    @Test
    @DisplayName("TT-04 Every field of a ticket type can be replaced")
    void updatesATicketType() {
        int event = createEvent();
        int id = createTicketType(event, 10);

        request()
                .body(Map.of("name", "VIP", "price", 450.5, "capacity", 40))
        .when()
                .put(TICKET_TYPE, event, id)
        .then()
                .spec(ApiResponses.ticketType(200))
                .body("id", equalTo(id))
                .body("eventId", equalTo(event))
                .body("name", equalTo("VIP"))
                .body("price", comparesEqualTo(new BigDecimal("450.50")))
                .body("capacity", equalTo(40));

        request()
        .when()
                .get(TICKET_TYPE, event, id)
        .then()
                .spec(ApiResponses.ticketType(200))
                .body("name", equalTo("VIP"))
                .body("price", comparesEqualTo(new BigDecimal("450.50")))
                .body("capacity", equalTo(40));
    }

    @Test
    @DisplayName("TT-05 A deleted ticket type can no longer be read")
    void deletesATicketType() {
        int event = createEvent();
        int id = createTicketType(event, 10);

        request().when().delete(TICKET_TYPE, event, id).then().spec(ApiResponses.noContent());

        request().when().get(TICKET_TYPE, event, id).then().spec(ApiResponses.notFound());
    }

    @ParameterizedTest(name = "TT-06 A ticket type is refused when {0} is \"{1}\"")
    @CsvSource(nullValues = "missing", value = {
            "name, missing", "name, ''", "name, '   '",
            "price, missing", "price, -0.01",
            "capacity, 0", "capacity, -1"})
    @DisplayName("TT-06 Invalid new ticket types are refused")
    void refusesAnInvalidTicketType(String field, String value) {
        Map<String, Object> ticketType = TestData.ticketType(10);
        ticketType.put(field, field.equals("name") || value == null ? value : new BigDecimal(value));

        request()
                .body(ticketType)
        .when()
                .post(TICKET_TYPES, createEvent())
        .then()
                .spec(ApiResponses.validationError(field));
    }

    @Test
    @DisplayName("TT-07 A refused update leaves the ticket type unchanged")
    void refusesAnInvalidUpdate() {
        int event = createEvent();
        int id = createTicketType(event, 10);

        request()
                .body(Map.of("name", "", "price", -1, "capacity", 0))
        .when()
                .put(TICKET_TYPE, event, id)
        .then()
                .spec(ApiResponses.validationError("name", "price", "capacity"));

        assertUnchanged(event, id);
    }

    @ParameterizedTest(name = "TT-08 {0} ticket types of an unknown event returns 404")
    @EnumSource(value = Method.class, names = {"GET", "POST"})
    @DisplayName("TT-08 Ticket types of an unknown event are not found")
    void doesNotFindTicketTypesOfAnUnknownEvent(Method method) {
        requestFor(method, TestData.ticketType(10))
        .when()
                .request(method, TICKET_TYPES, unknownEvent())
        .then()
                .spec(ApiResponses.notFound());
    }

    @ParameterizedTest(name = "TT-08 {0} a ticket type through an unknown event returns 404")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @DisplayName("TT-08 A ticket type is not found through an unknown event")
    void doesNotFindATicketTypeThroughAnUnknownEvent(Method method) {
        int id = createTicketType(createEvent(), 10);

        requestFor(method, TestData.ticketType(10))
        .when()
                .request(method, TICKET_TYPE, unknownEvent(), id)
        .then()
                .spec(ApiResponses.notFound());
    }

    @ParameterizedTest(name = "TT-08 {0} an unknown ticket type returns 404")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @DisplayName("TT-08 Unknown ticket types are not found")
    void doesNotFindAnUnknownTicketType(Method method) {
        int event = createEvent();

        requestFor(method, TestData.ticketType(10))
        .when()
                .request(method, TICKET_TYPE, event, unknownTicketType(event))
        .then()
                .spec(ApiResponses.notFound());
    }

    @ParameterizedTest(name = "TT-09 {0} a ticket type through another event returns 404")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @DisplayName("TT-09 A ticket type cannot be reached through another event")
    void doesNotReachATicketTypeThroughAnotherEvent(Method method) {
        int owner = createEvent();
        int id = createTicketType(owner, 10);
        int otherEvent = createEvent();

        requestFor(method, Map.of("name", "Changed", "price", 1, "capacity", 1))
        .when()
                .request(method, TICKET_TYPE, otherEvent, id)
        .then()
                .spec(ApiResponses.notFound());

        assertUnchanged(owner, id);
    }

    @ParameterizedTest(name = "TT-10 {0} {1} returns 400")
    @CsvSource({
            "GET, /api/events/abc/ticket-types",
            "POST, /api/events/abc/ticket-types",
            "GET, /api/events/1/ticket-types/abc",
            "PUT, /api/events/1/ticket-types/abc",
            "DELETE, /api/events/1/ticket-types/abc",
            "GET, /api/events/abc/ticket-types/1",
            "PUT, /api/events/abc/ticket-types/1",
            "DELETE, /api/events/abc/ticket-types/1"})
    @DisplayName("TT-10 Non-numeric ids are refused")
    void refusesANonNumericId(Method method, String path) {
        requestFor(method, TestData.ticketType(10))
        .when()
                .request(method, path)
        .then()
                .spec(ApiResponses.basicError(path));
    }

    @ParameterizedTest(name = "TT-11 POST refuses {0}")
    @CsvSource({"malformed JSON, true", "a missing capacity, false"})
    @DisplayName("TT-11 Unreadable new ticket types are refused")
    void refusesAnUnreadableTicketType(String problem, boolean malformed) {
        int event = createEvent();

        request()
                .body(unreadableBody(malformed))
        .when()
                .post(TICKET_TYPES, event)
        .then()
                .spec(ApiResponses.basicError("/api/events/" + event + "/ticket-types"));
    }

    @ParameterizedTest(name = "TT-11 PUT refuses {0}")
    @CsvSource({"malformed JSON, true", "a missing capacity, false"})
    @DisplayName("TT-11 Unreadable updates are refused")
    void refusesAnUnreadableUpdate(String problem, boolean malformed) {
        int event = createEvent();
        int id = createTicketType(event, 10);

        request()
                .body(unreadableBody(malformed))
        .when()
                .put(TICKET_TYPE, event, id)
        .then()
                .spec(ApiResponses.basicError("/api/events/" + event + "/ticket-types/" + id));
    }

    @Test
    @DisplayName("TT-12 The lowest valid price and capacity are accepted")
    void acceptsTheLowestPriceAndCapacity() {
        request()
                .body(Map.of("name", "Free entry", "price", 0, "capacity", 1))
        .when()
                .post(TICKET_TYPES, createEvent())
        .then()
                .spec(ApiResponses.ticketType(201))
                .body("price", comparesEqualTo(0))
                .body("capacity", equalTo(1));
    }

    @Test
    @DisplayName("TT-13 An event without ticket types returns an empty list")
    void listsNoTicketTypes() {
        request()
        .when()
                .get(TICKET_TYPES, createEvent())
        .then()
                .spec(ApiResponses.ticketTypeList())
                .body("$", empty());
    }

    private static String unreadableBody(boolean malformed) {
        return malformed ? MALFORMED_JSON : "{\"name\":\"Standard\",\"price\":150.25}";
    }

    /** The ticket type still has the values that {@link #createTicketType} gave it, with a capacity of 10. */
    private void assertUnchanged(int event, int id) {
        request()
        .when()
                .get(TICKET_TYPE, event, id)
        .then()
                .spec(ApiResponses.ticketType(200))
                .body("name", equalTo("Standard"))
                .body("price", comparesEqualTo(new BigDecimal("150.25")))
                .body("capacity", equalTo(10));
    }
}
