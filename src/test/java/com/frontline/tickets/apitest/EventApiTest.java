package com.frontline.tickets.apitest;

import static com.frontline.tickets.apitest.support.ApiRequests.EVENT;
import static com.frontline.tickets.apitest.support.ApiRequests.EVENTS;
import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPE;
import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPES;
import static com.frontline.tickets.apitest.support.ApiRequests.request;
import static com.frontline.tickets.apitest.support.ApiRequests.requestFor;
import static com.frontline.tickets.apitest.support.TestData.MALFORMED_JSON;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;

import com.frontline.tickets.apitest.support.ApiResponses;
import com.frontline.tickets.apitest.support.ApiTestBase;
import com.frontline.tickets.apitest.support.TestData;
import io.qameta.allure.Description;
import io.restassured.http.Method;
import io.restassured.response.Response;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("Events")
class EventApiTest extends ApiTestBase {

    @Test
    @DisplayName("EV-01 Events are listed in id order")
    @Description("The website shows events from this list, so none may be missing and the order must stay "
            + "the same.")
    void listsEvents() {
        int first = createEvent();
        int second = createEvent();

        List<Integer> ids =
                request()
                        .when()
                        .get(EVENTS)
                        .then()
                        .spec(ApiResponses.eventList())
                        .body("id", hasItems(first, second))
                        .extract().path("id");

        assertThat("ids in ascending order", ids, equalTo(ids.stream().sorted().toList()));
    }

    @Test
    @DisplayName("EV-02 An event can be read")
    @Description("Every detail of the event must come back exactly as it was entered.")
    void readsAnEvent() {
        Map<String, Object> event = TestData.event();
        int id = createEvent(event);

        request()
                .when()
                .get(EVENT, id)
                .then()
                .spec(ApiResponses.event(200))
                .body("id", equalTo(id))
                .body("name", equalTo(event.get("name")))
                .body("venue", equalTo(event.get("venue")))
                .body("startsAt", equalTo(event.get("startsAt")));
    }

    @Test
    @DisplayName("EV-03 A new event is saved and its Location leads to it")
    @Description("A new event must really be stored, and the address returned for it must work.")
    void createsAnEvent() {
        Map<String, Object> event = TestData.event();

        Response created = request().body(event).when().post(EVENTS);
        int id = deleteAfterTest(created.then().statusCode(201).extract().path("id"));

        created.then()
                .spec(ApiResponses.event(201))
                .header("Location", endsWith("/api/events/" + id))
                .body("name", equalTo(event.get("name")))
                .body("venue", equalTo(event.get("venue")))
                .body("startsAt", equalTo(event.get("startsAt")));

        request()
                .when()
                .get(created.header("Location"))
                .then()
                .spec(ApiResponses.event(200))
                .body("id", equalTo(id))
                .body("name", equalTo(event.get("name")));
    }

    @Test
    @DisplayName("EV-04 Every field of an event can be replaced")
    @Description("An update must be stored, not only confirmed. The event is read again to prove it.")
    void updatesAnEvent() {
        int id = createEvent();
        Map<String, Object> changes =
                Map.of("name", "Harbour Blues", "venue", "Tema Hall", "startsAt", "2099-06-01T20:15:30");

        request()
                .body(changes)
                .when()
                .put(EVENT, id)
                .then()
                .spec(ApiResponses.event(200))
                .body("id", equalTo(id))
                .body("name", equalTo("Harbour Blues"))
                .body("venue", equalTo("Tema Hall"))
                .body("startsAt", equalTo("2099-06-01T20:15:30"));

        request()
                .when()
                .get(EVENT, id)
                .then()
                .spec(ApiResponses.event(200))
                .body("name", equalTo("Harbour Blues"))
                .body("venue", equalTo("Tema Hall"))
                .body("startsAt", equalTo("2099-06-01T20:15:30"));
    }

    @Test
    @DisplayName("EV-05 A deleted event can no longer be read")
    @Description("A deleted event must be gone when it is read again.")
    void deletesAnEvent() {
        int id = createEvent();

        request().when().delete(EVENT, id).then().spec(ApiResponses.noContent());

        request().when().get(EVENT, id).then().spec(ApiResponses.notFound());
    }

    @ParameterizedTest(name = "({0}: {1})")
    @CsvSource({
            "name, missing", "name, empty", "name, blank",
            "venue, missing", "venue, empty", "venue, blank",
            "startsAt, missing"})
    @DisplayName("EV-06 Invalid new events are refused")
    @Description("An event without a name, venue or start time must be refused, and the error must name "
            + "the field at fault.")
    void refusesAnInvalidEvent(String field, String problem) {
        Map<String, Object> event = TestData.event();
        TestData.makeInvalid(event, field, problem);

        request()
                .body(event)
                .when()
                .post(EVENTS)
                .then()
                .spec(ApiResponses.validationError(field));
    }

    @Test
    @DisplayName("EV-07 A refused update leaves the event unchanged")
    @Description("Invalid data must never overwrite a valid event.")
    void refusesAnInvalidUpdate() {
        Map<String, Object> event = TestData.event();
        int id = createEvent(event);

        request()
                .body(Map.of("name", "", "venue", "Changed venue"))
                .when()
                .put(EVENT, id)
                .then()
                .spec(ApiResponses.validationError("name", "startsAt"));

        request()
                .when()
                .get(EVENT, id)
                .then()
                .spec(ApiResponses.event(200))
                .body("name", equalTo(event.get("name")))
                .body("venue", equalTo(event.get("venue")))
                .body("startsAt", equalTo(event.get("startsAt")));
    }

    @ParameterizedTest(name = "({0})")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @DisplayName("EV-08 Unknown events are not found")
    @Description("A request for an event that does not exist must get a clear 'not found' and must not "
            + "create anything.")
    void doesNotFindAnUnknownEvent(Method method) {
        int unknown = unknownEvent();

        requestFor(method, TestData.event())
                .when()
                .request(method, EVENT, unknown)
                .then()
                .spec(ApiResponses.notFound());

        request().when().get(EVENT, unknown).then().spec(ApiResponses.notFound());
    }

    @ParameterizedTest(name = "({0})")
    @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
    @DisplayName("EV-09 Non-numeric event ids are refused")
    @Description("A mistyped id must be refused as a bad request, not cause a server error.")
    void refusesANonNumericId(Method method) {
        requestFor(method, TestData.event())
                .when()
                .request(method, EVENT, "abc")
                .then()
                .spec(ApiResponses.basicError("/api/events/abc"));
    }

    @Test
    @DisplayName("EV-10 A malformed body is refused by POST")
    @Description("Unreadable JSON must be refused as a bad request, not cause a server error. The error "
            + "body differs from the OpenAPI document (contract gap G2).")
    void refusesMalformedJsonOnCreate() {
        request()
                .body(MALFORMED_JSON)
                .when()
                .post(EVENTS)
                .then()
                .spec(ApiResponses.basicError("/api/events"));
    }

    @Test
    @DisplayName("EV-10 A malformed body is refused by PUT")
    @Description("Unreadable JSON must be refused as a bad request, not cause a server error. The error "
            + "body differs from the OpenAPI document (contract gap G2).")
    void refusesMalformedJsonOnUpdate() {
        int id = createEvent();

        request()
                .body(MALFORMED_JSON)
                .when()
                .put(EVENT, id)
                .then()
                .spec(ApiResponses.basicError("/api/events/" + id));
    }

    @Test
    @DisplayName("EV-11 Deleting an event removes its ticket types")
    @Description("No ticket type may remain on sale for an event that no longer exists.")
    void deletingAnEventRemovesItsTicketTypes() {
        int event = createEvent();
        int ticketType = createTicketType(event, 10);

        request().when().delete(EVENT, event).then().spec(ApiResponses.noContent());

        request().when().get(TICKET_TYPE, event, ticketType).then().spec(ApiResponses.notFound());
        request().when().get(TICKET_TYPES, event).then().spec(ApiResponses.notFound());
    }

    @Test
    @DisplayName("EV-12 A start time with a time zone offset is refused")
    @Description("Start times are local to the venue. An offset such as +02:00 must be refused, not "
            + "misread as another time. The OpenAPI document allows it (contract gap G3).")
    void refusesAStartTimeWithAnOffset() {
        Map<String, Object> event = TestData.event();
        event.put("startsAt", "2099-06-01T20:15:30+02:00");

        request()
                .body(event)
                .when()
                .post(EVENTS)
                .then()
                .spec(ApiResponses.basicError("/api/events"));
    }
}
