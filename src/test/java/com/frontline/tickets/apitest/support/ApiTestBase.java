package com.frontline.tickets.apitest.support;

import static com.frontline.tickets.apitest.support.ApiRequests.CLAIMS;
import static com.frontline.tickets.apitest.support.ApiRequests.EVENT;
import static com.frontline.tickets.apitest.support.ApiRequests.EVENTS;
import static com.frontline.tickets.apitest.support.ApiRequests.IDEMPOTENCY_KEY;
import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPE;
import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPES;
import static com.frontline.tickets.apitest.support.ApiRequests.request;
import static com.frontline.tickets.apitest.support.ApiRequests.unrecordedRequest;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.oneOf;
import static org.junit.jupiter.api.Assertions.assertAll;

import io.restassured.response.Response;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;

/** Creates the data a test needs through the API, and deletes the test's events afterwards. */
public abstract class ApiTestBase {

    // JUnit creates a new instance for every test, so tests never share this list.
    private final List<Integer> createdEvents = new ArrayList<>();

    /**
     * Deleting an event also removes its ticket types. Claims cannot be deleted through the API.
     * A 404 is accepted, because some tests delete their event themselves. Every event is tried before
     * a failure is reported.
     */
    @AfterEach
    void deleteCreatedEvents() {
        assertAll("Deleting the test's events", createdEvents.stream().map(id -> () ->
                assertThat("status of DELETE event " + id,
                        unrecordedRequest().delete(EVENT, id).statusCode(), oneOf(204, 404))));
    }

    protected int createEvent() {
        return createEvent(TestData.event());
    }

    protected int createEvent(Map<String, Object> body) {
        int id = request().body(body).post(EVENTS).then().statusCode(201).extract().path("id");
        return deleteAfterTest(id);
    }

    /** Registers an event that the test created itself. */
    protected int deleteAfterTest(int eventId) {
        createdEvents.add(eventId);
        return eventId;
    }

    protected int createTicketType(int eventId, int capacity) {
        return request().body(TestData.ticketType(capacity)).post(TICKET_TYPES, eventId)
                .then().statusCode(201).extract().path("id");
    }

    protected void changeCapacity(int event, int ticketType, int capacity) {
        request().body(TestData.ticketType(capacity)).put(TICKET_TYPE, event, ticketType)
                .then().spec(ApiResponses.ticketType(200)).body("capacity", equalTo(capacity));
    }

    /** An id that existed and was deleted, so it is certain to be unknown. */
    protected int unknownEvent() {
        int id = createEvent();
        request().delete(EVENT, id).then().statusCode(204);
        return id;
    }

    protected int unknownTicketType(int eventId) {
        int id = createTicketType(eventId, 1);
        request().delete(TICKET_TYPE, eventId, id).then().statusCode(204);
        return id;
    }

    /** Sends a claim and returns the response unchecked, so each test states what it expects. */
    protected Response claim(int eventId, int ticketTypeId, String key, Map<String, Object> buyer) {
        return request().header(IDEMPOTENCY_KEY, key).body(buyer).when().post(CLAIMS, eventId, ticketTypeId);
    }
}
