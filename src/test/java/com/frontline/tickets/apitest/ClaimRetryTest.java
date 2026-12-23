package com.frontline.tickets.apitest;

import static com.frontline.tickets.apitest.support.ApiRequests.CLAIMS;
import static com.frontline.tickets.apitest.support.ApiRequests.IDEMPOTENCY_KEY;
import static com.frontline.tickets.apitest.support.ApiRequests.IDEMPOTENT_REPLAYED;
import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPE;
import static com.frontline.tickets.apitest.support.ApiRequests.request;
import static com.frontline.tickets.apitest.support.TestData.buyer;
import static com.frontline.tickets.apitest.support.TestData.newKey;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import com.frontline.tickets.apitest.support.ApiResponses;
import com.frontline.tickets.apitest.support.ApiTestBase;
import com.frontline.tickets.apitest.support.ConcurrentRequests;
import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.restassured.response.Response;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Proves that retrying a claim never issues a second ticket.
 *
 * <p>The API does not report how many tickets were sold, so the tests measure it: when a ticket type has a
 * capacity of 2 and one purchase was made, exactly one more buyer must succeed.
 */
@DisplayName("Claims: retry safety")
class ClaimRetryTest extends ApiTestBase {

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("CL-03 Retrying a claim never issues a second ticket")
    @Description("The key retry-safety proof. A buyer whose connection fails may send the same claim "
            + "again. There are 2 tickets: buyer A claims one and retries three times, then buyer B "
            + "must still get the other. If any retry had issued a second ticket, none would be left "
            + "for buyer B.")
    void retryNeverIssuesASecondTicket() {
        String key = newKey();
        Map<String, Object> buyerA = buyer("Ama Mensah");

        int event = createEvent();
        int ticketType = Allure.step("Given a ticket type with 2 tickets", () -> createTicketType(event, 2));

        Response original = Allure.step("And buyer A has claimed one", () -> {
            Response response = claim(event, ticketType, key, buyerA);
            response.then().spec(ApiResponses.newClaim());
            return response;
        });

        for (int retry = 1; retry <= 3; retry++) {
            Allure.step("When buyer A sends the same claim again (retry " + retry + "), then it returns the original",
                    () -> {
                        claim(event, ticketType, key, buyerA).then().spec(ApiResponses.replayOf(original));
                    });
        }

        assertOneTicketLeft(event, ticketType);
    }

    @Test
    @DisplayName("CL-04 A buyer who retries after the event sells out still gets the original ticket")
    @Description("A buyer who already holds a ticket must never be told 'sold out' because the first "
            + "answer was lost.")
    void retryAfterSellOutReturnsTheOriginalTicket() {
        int event = createEvent();
        int ticketType = createTicketType(event, 1);
        String key = newKey();
        Response original = claim(event, ticketType, key, buyer("Ama Mensah"));
        original.then().spec(ApiResponses.newClaim());
        claim(event, ticketType, newKey(), buyer("Kofi Boateng")).then().spec(ApiResponses.soldOut());

        claim(event, ticketType, key, buyer("Ama Mensah"))
        .then()
                .spec(ApiResponses.replayOf(original));
    }

    @Test
    @DisplayName("CL-05 Identical claims sent at the same time issue one ticket")
    @Description("20 copies of one claim arrive together, as when a buyer clicks repeatedly. They must "
            + "result in one ticket.")
    void simultaneousRetriesIssueOneTicket() throws Exception {
        int copies = 20;
        int event = createEvent();
        int ticketType = createTicketType(event, 2);
        String key = newKey();

        List<Response> responses = ConcurrentRequests.sendTogether(copies, (request, number) ->
                request.header(IDEMPOTENCY_KEY, key).body(buyer("Ama Mensah")).post(CLAIMS, event, ticketType));

        responses.forEach(response -> response.then().spec(ApiResponses.claim(201)));
        assertThat("different claims returned",
                responses.stream().map(response -> response.<Integer>path("id")).distinct().count(), equalTo(1L));
        assertThat("responses marked as a replay",
                responses.stream().filter(response -> "true".equals(response.header(IDEMPOTENT_REPLAYED))).count(),
                equalTo(copies - 1L));

        assertOneTicketLeft(event, ticketType);
    }

    @Test
    @DisplayName("CL-06 A key cannot be reused by a different buyer")
    @Description("One buyer must never receive another buyer's ticket by sending the same key.")
    void refusesAReusedKey() {
        int event = createEvent();
        int ticketType = createTicketType(event, 2);
        String key = newKey();
        claim(event, ticketType, key, buyer("Ama Mensah")).then().spec(ApiResponses.newClaim());

        claim(event, ticketType, key, buyer("Esi Owusu"))
        .then()
                .spec(ApiResponses.conflict(IDEMPOTENCY_KEY));

        assertOneTicketLeft(event, ticketType);
    }

    @Test
    @DisplayName("CL-06 A key cannot be reused for a different ticket type")
    @Description("A buyer who sends an old key for a different ticket must be told so, not given the old "
            + "ticket as if it were the new one.")
    void refusesAKeyReusedForAnotherTicketType() {
        int event = createEvent();
        int claimed = createTicketType(event, 2);
        int other = createTicketType(event, 1);
        String key = newKey();
        claim(event, claimed, key, buyer("Ama Mensah")).then().spec(ApiResponses.newClaim());

        claim(event, other, key, buyer("Ama Mensah"))
        .then()
                .spec(ApiResponses.conflict(IDEMPOTENCY_KEY));

        assertOneTicketLeft(event, claimed);
        assertOneTicketLeft(event, other);
    }

    @Test
    @DisplayName("CL-07 The same buyer can buy a second ticket with a new key")
    @Description("Protection against retries must not block a real second purchase.")
    void newKeyIsANewPurchase() {
        int event = createEvent();
        int ticketType = createTicketType(event, 2);
        Response first = claim(event, ticketType, newKey(), buyer("Ama Mensah"));
        first.then().spec(ApiResponses.newClaim());

        claim(event, ticketType, newKey(), buyer("Ama Mensah"))
        .then()
                .spec(ApiResponses.newClaim())
                .body("id", not(equalTo(first.path("id"))))
                .body("ticketReference", not(equalTo(first.path("ticketReference"))));
    }

    @Test
    @DisplayName("CL-19 The key of a refused claim can be used again")
    @Description("A refused claim issues nothing, so its key is still unused. When a ticket becomes "
            + "available, the same request must succeed.")
    void acceptsTheKeyOfARefusedClaim() {
        int event = createEvent();
        int ticketType = createTicketType(event, 1);
        String key = newKey();
        claim(event, ticketType, newKey(), buyer("Ama Mensah")).then().spec(ApiResponses.newClaim());
        claim(event, ticketType, key, buyer("Kofi Boateng")).then().spec(ApiResponses.soldOut());

        changeCapacity(event, ticketType, 2);

        claim(event, ticketType, key, buyer("Kofi Boateng"))
        .then()
                .spec(ApiResponses.newClaim());
    }

    @Test
    @DisplayName("CL-20 A buyer who retries after the ticket type is deleted still gets the original ticket")
    @Description("A purchase stays valid when its ticket type is withdrawn, so a retry must not be told "
            + "'not found'.")
    void retryAfterDeletionReturnsTheOriginalTicket() {
        int event = createEvent();
        int ticketType = createTicketType(event, 1);
        String key = newKey();
        Response original = claim(event, ticketType, key, buyer("Ama Mensah"));
        original.then().spec(ApiResponses.newClaim());
        request().delete(TICKET_TYPE, event, ticketType).then().statusCode(204);

        claim(event, ticketType, key, buyer("Ama Mensah"))
        .then()
                .spec(ApiResponses.replayOf(original));
    }

    private void assertOneTicketLeft(int event, int ticketType) {
        Allure.step("Then one ticket is left: buyer B gets it", () -> {
            claim(event, ticketType, newKey(), buyer("Kofi Boateng")).then().spec(ApiResponses.newClaim());
        });
        Allure.step("And buyer C is told the tickets are sold out", () -> {
            claim(event, ticketType, newKey(), buyer("Yaw Darko")).then().spec(ApiResponses.soldOut());
        });
    }
}
