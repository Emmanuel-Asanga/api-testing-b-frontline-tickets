package com.frontline.tickets.apitest;

import static com.frontline.tickets.apitest.support.ApiRequests.CLAIM;
import static com.frontline.tickets.apitest.support.ApiRequests.CLAIMS;
import static com.frontline.tickets.apitest.support.ApiRequests.EVENT;
import static com.frontline.tickets.apitest.support.ApiRequests.IDEMPOTENCY_KEY;
import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPE;
import static com.frontline.tickets.apitest.support.ApiRequests.request;
import static com.frontline.tickets.apitest.support.TestData.MALFORMED_JSON;
import static com.frontline.tickets.apitest.support.TestData.buyer;
import static com.frontline.tickets.apitest.support.TestData.newKey;
import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;

import com.frontline.tickets.apitest.support.ApiResponses;
import com.frontline.tickets.apitest.support.ApiTestBase;
import com.frontline.tickets.apitest.support.TestData;
import io.qameta.allure.Description;
import io.restassured.response.Response;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Claims")
class ClaimApiTest extends ApiTestBase {

    @Test
    @DisplayName("CL-01 A buyer can claim an available ticket")
    @Description("A successful claim must show the right event, price and buyer, and give the address "
            + "where the claim can be read.")
    void issuesATicket() {
        int event = createEvent();
        int ticketType = createTicketType(event, 10);

        Response claimed =
                request()
                        .header(IDEMPOTENCY_KEY, newKey())
                        .body(Map.of("buyerName", "Ama Mensah", "buyerEmail", "ama.mensah@example.com"))
                .when()
                        .post(CLAIMS, event, ticketType);

        int id = claimed.then()
                .spec(ApiResponses.newClaim())
                .body("status", equalTo("ISSUED"))
                .body("eventId", equalTo(event))
                .body("eventName", equalTo("Harbour Jazz"))
                .body("ticketTypeId", equalTo(ticketType))
                .body("ticketTypeName", equalTo("Standard"))
                .body("price", comparesEqualTo(new BigDecimal("150.25")))
                .body("buyerName", equalTo("Ama Mensah"))
                .body("buyerEmail", equalTo("ama.mensah@example.com"))
                .extract().path("id");
        claimed.then().header("Location", endsWith("/api/claims/" + id));
    }

    @Test
    @DisplayName("CL-02 A claim can be read through its Location")
    @Description("The claim must really be stored: reading it back must give the same details the buyer "
            + "received.")
    void readsAClaimThroughItsLocation() {
        int event = createEvent();
        Response claimed = claim(event, createTicketType(event, 10), newKey(), buyer("Ama Mensah"));
        claimed.then().spec(ApiResponses.newClaim());

        request()
        .when()
                .get(claimed.header("Location"))
        .then()
                .spec(ApiResponses.readBackOf(claimed));
    }

    @Test
    @DisplayName("CL-11 An event that has started no longer sells tickets")
    @Description("Selling tickets for an event that has already started would lead to refunds.")
    void refusesAClaimAfterTheEventHasStarted() {
        // Two days ago, so the result does not depend on the time zone of either machine.
        int event = createEvent(TestData.eventStartingAt(LocalDateTime.now().minusDays(2)));
        int ticketType = createTicketType(event, 10);

        claim(event, ticketType, newKey(), buyer("Ama Mensah"))
        .then()
                .spec(ApiResponses.conflict("started"));
    }

    @ParameterizedTest(name = "CL-12 A claim is refused when {0} is \"{1}\", and no ticket is used")
    @CsvSource(nullValues = "missing", value = {
            "buyerName, missing", "buyerName, ''", "buyerName, '   '",
            "buyerEmail, missing", "buyerEmail, ''", "buyerEmail, not-an-email"})
    @DisplayName("CL-12 Invalid buyers are refused without using a ticket")
    @Description("A claim without valid buyer details must be refused and must not use up a ticket. A "
            + "valid buyer then gets the last one.")
    void refusesAnInvalidBuyer(String field, String value) {
        int event = createEvent();
        int ticketType = createTicketType(event, 1);
        Map<String, Object> invalidBuyer = buyer("Ama Mensah");
        invalidBuyer.put(field, value);

        claim(event, ticketType, newKey(), invalidBuyer)
        .then()
                .spec(ApiResponses.validationError(field));

        claim(event, ticketType, newKey(), buyer("Kofi Boateng"))
        .then()
                .spec(ApiResponses.newClaim());
    }

    @Test
    @DisplayName("CL-13 The longest valid buyer name and email are accepted")
    @Description("A buyer with a long name or email address must still be able to claim: up to 100 and 254 "
            + "characters.")
    void acceptsTheLongestBuyerDetails() {
        int event = createEvent();
        String name = "n".repeat(100);
        String email = emailOfLength(254);

        claim(event, createTicketType(event, 10), newKey(), Map.of("buyerName", name, "buyerEmail", email))
        .then()
                .spec(ApiResponses.newClaim())
                .body("buyerName", equalTo(name))
                .body("buyerEmail", equalTo(email));
    }

    @Test
    @DisplayName("CL-13 A buyer name or email that is one character too long is refused")
    @Description("Values just above the limits must be refused with a clear error, not cause a server "
            + "error.")
    void refusesBuyerDetailsThatAreTooLong() {
        int event = createEvent();
        Map<String, Object> buyer = Map.of("buyerName", "n".repeat(101), "buyerEmail", emailOfLength(255));

        claim(event, createTicketType(event, 10), newKey(), buyer)
        .then()
                .spec(ApiResponses.validationError("buyerName", "buyerEmail"));
    }

    @Test
    @DisplayName("CL-14 A claim without an Idempotency-Key is refused")
    @Description("Without this key the API could not recognise a retry, so a claim without one must be "
            + "refused.")
    void refusesAMissingKey() {
        int event = createEvent();
        int ticketType = createTicketType(event, 10);

        request()
                .body(buyer("Ama Mensah"))
        .when()
                .post(CLAIMS, event, ticketType)
        .then()
                .spec(ApiResponses.validationError(IDEMPOTENCY_KEY));
    }

    @ParameterizedTest(name = "CL-14 An Idempotency-Key of {0} spaces is refused")
    @ValueSource(ints = {0, 3})
    @DisplayName("CL-14 A blank Idempotency-Key is refused")
    @Description("A blank key would not identify a purchase, so it must be refused like a missing one.")
    void refusesABlankKey(int spaces) {
        int event = createEvent();

        claim(event, createTicketType(event, 10), " ".repeat(spaces), buyer("Ama Mensah"))
        .then()
                .spec(ApiResponses.validationError(IDEMPOTENCY_KEY));
    }

    @Test
    @DisplayName("CL-14 An Idempotency-Key of 255 characters is accepted and one of 256 is refused")
    @Description("The key length limit must match the documented one: 255 characters.")
    void limitsTheKeyLength() {
        int event = createEvent();
        int ticketType = createTicketType(event, 10);
        String longestKey = newKey() + "k".repeat(255 - 36);

        claim(event, ticketType, longestKey, buyer("Ama Mensah")).then().spec(ApiResponses.newClaim());

        claim(event, ticketType, longestKey + "k", buyer("Ama Mensah"))
        .then()
                .spec(ApiResponses.validationError(IDEMPOTENCY_KEY));
    }

    @Test
    @DisplayName("CL-15 A malformed claim is refused")
    @Description("Unreadable JSON must be refused with the standard error body.")
    void refusesMalformedJson() {
        int event = createEvent();
        int ticketType = createTicketType(event, 10);

        request()
                .header(IDEMPOTENCY_KEY, newKey())
                .body(MALFORMED_JSON)
        .when()
                .post(CLAIMS, event, ticketType)
        .then()
                .spec(ApiResponses.malformedClaim());
    }

    @ParameterizedTest(name = "CL-15 A claim with a non-numeric {2} is refused")
    @CsvSource({"abc, 1, eventId", "1, abc, ticketTypeId"})
    @DisplayName("CL-15 Claims with non-numeric ids are refused")
    @Description("A mistyped id must be refused with an error that names it.")
    void refusesANonNumericId(String event, String ticketType, String invalidField) {
        request()
                .header(IDEMPOTENCY_KEY, newKey())
                .body(buyer("Ama Mensah"))
        .when()
                .post(CLAIMS, event, ticketType)
        .then()
                .spec(ApiResponses.validationError(invalidField));
    }

    @Test
    @DisplayName("CL-16 A claim for an unknown event is not found")
    @Description("No ticket may be issued for an event that does not exist.")
    void doesNotFindAnUnknownEvent() {
        int ticketType = createTicketType(createEvent(), 10);

        claim(unknownEvent(), ticketType, newKey(), buyer("Ama Mensah")).then().spec(ApiResponses.notFound());
    }

    @Test
    @DisplayName("CL-16 A claim for an unknown ticket type is not found")
    @Description("No ticket may be issued for a ticket type that does not exist.")
    void doesNotFindAnUnknownTicketType() {
        int event = createEvent();

        claim(event, unknownTicketType(event), newKey(), buyer("Ama Mensah")).then().spec(ApiResponses.notFound());
    }

    @Test
    @DisplayName("CL-16 A claim for another event's ticket type is not found")
    @Description("A ticket must never be issued under the wrong event.")
    void doesNotFindAnotherEventsTicketType() {
        int ticketType = createTicketType(createEvent(), 10);

        claim(createEvent(), ticketType, newKey(), buyer("Ama Mensah")).then().spec(ApiResponses.notFound());
    }

    @Test
    @DisplayName("CL-17 An unknown claim is not found")
    @Description("A request for a claim that does not exist must get a clear 'not found'.")
    void doesNotFindAnUnknownClaim() {
        request().when().get(CLAIM, Long.MAX_VALUE).then().spec(ApiResponses.notFound());
    }

    @Test
    @DisplayName("CL-17 A non-numeric claim id is refused")
    @Description("A mistyped claim id must be refused with an error that names it.")
    void refusesANonNumericClaimId() {
        request().when().get(CLAIM, "abc").then().spec(ApiResponses.validationError("claimId"));
    }

    @Test
    @DisplayName("CL-18 A claim keeps what was bought after its event and ticket type change or are deleted")
    @Description("What a buyer bought, and the price paid, must stay on record even after the event is "
            + "renamed, repriced or deleted.")
    void keepsPurchaseHistory() {
        int event = createEvent();
        int ticketType = createTicketType(event, 10);
        Response claimed = claim(event, ticketType, newKey(), buyer("Ama Mensah"));
        claimed.then().spec(ApiResponses.newClaim());
        int id = claimed.path("id");

        Map<String, Object> renamedEvent = TestData.event();
        renamedEvent.put("name", "Renamed event");
        request().body(renamedEvent).put(EVENT, event).then().statusCode(200);
        request().body(Map.of("name", "Renamed type", "price", 999, "capacity", 10))
                .put(TICKET_TYPE, event, ticketType).then().statusCode(200);

        request().when().get(CLAIM, id).then().spec(ApiResponses.readBackOf(claimed));

        request().delete(TICKET_TYPE, event, ticketType).then().statusCode(204);
        request().delete(EVENT, event).then().statusCode(204);

        request().when().get(CLAIM, id).then().spec(ApiResponses.readBackOf(claimed));
    }

    /** A valid address of exactly this length: at most 64 characters before the @, and 63 per domain label. */
    private static String emailOfLength(int length) {
        String start = "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + ".";
        String end = ".com";
        return start + "d".repeat(length - start.length() - end.length()) + end;
    }
}
