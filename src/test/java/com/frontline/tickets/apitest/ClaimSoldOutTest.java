package com.frontline.tickets.apitest;

import static com.frontline.tickets.apitest.support.ApiRequests.CLAIMS;
import static com.frontline.tickets.apitest.support.ApiRequests.IDEMPOTENCY_KEY;
import static com.frontline.tickets.apitest.support.ApiRequests.TICKET_TYPE;
import static com.frontline.tickets.apitest.support.ApiRequests.request;
import static com.frontline.tickets.apitest.support.TestData.buyer;
import static com.frontline.tickets.apitest.support.TestData.newKey;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import com.frontline.tickets.apitest.support.ApiResponses;
import com.frontline.tickets.apitest.support.ApiTestBase;
import com.frontline.tickets.apitest.support.ConcurrentRequests;
import com.frontline.tickets.apitest.support.TestData;
import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.restassured.response.Response;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Proves that an event never sells more tickets than its capacity. */
@DisplayName("Claims: sold out")
class ClaimSoldOutTest extends ApiTestBase {

    @Test
    @DisplayName("CL-08 A sold-out event refuses a claim and issues no ticket")
    @Description("The key sold-out proof. The only ticket is taken, so buyer B must be refused. One ticket "
            + "is then added: buyer C must get it and buyer D must not. If the refused claim had been "
            + "stored, buyer C would be refused too.")
    void soldOutEventRefusesAClaim() {
        int event = createEvent();
        int ticketType = Allure.step("Given an event with one ticket, claimed by buyer A", () -> {
            int id = createTicketType(event, 1);
            claim(event, id, newKey(), buyer("Ama Mensah")).then().spec(ApiResponses.newClaim());
            return id;
        });

        Allure.step("When buyer B claims, then the claim is refused as sold out", () -> {
            claim(event, ticketType, newKey(), buyer("Kofi Boateng")).then().spec(ApiResponses.soldOut());
        });

        // If the refused claim had been stored, it would fill the added place and buyer C would be refused.
        Allure.step("And when one ticket is added, buyer C gets it", () -> {
            changeCapacity(event, ticketType, 2);
            claim(event, ticketType, newKey(), buyer("Esi Owusu")).then().spec(ApiResponses.newClaim());
        });
        Allure.step("And buyer D is told the tickets are sold out", () -> {
            claim(event, ticketType, newKey(), buyer("Yaw Darko")).then().spec(ApiResponses.soldOut());
        });
    }

    @Test
    @DisplayName("CL-09 Buyers claiming at the same time cannot oversell an event")
    @Description("20 buyers compete for 3 tickets at the same moment. Exactly 3 may succeed.")
    void simultaneousClaimsNeverOversell() throws Exception {
        int capacity = 3;
        int buyers = 20;
        int event = createEvent();
        int ticketType = createTicketType(event, capacity);

        List<Response> responses = ConcurrentRequests.sendTogether(buyers, (request, number) ->
                request.header(IDEMPOTENCY_KEY, newKey()).body(buyer("Buyer " + number))
                        .post(CLAIMS, event, ticketType));

        List<Response> issued = responses.stream().filter(response -> response.statusCode() == 201).toList();
        List<Response> refused = responses.stream().filter(response -> response.statusCode() != 201).toList();
        assertThat("tickets issued", issued, hasSize(capacity));
        issued.forEach(response -> response.then().spec(ApiResponses.newClaim()));
        refused.forEach(response -> response.then().spec(ApiResponses.soldOut()));
        assertThat("different claims issued",
                issued.stream().map(response -> response.<Integer>path("id")).distinct().count(),
                equalTo((long) capacity));
    }

    @Test
    @DisplayName("CL-10 Lowering the capacity below the tickets issued refuses new claims")
    @Description("Changing the capacity must not make the API forget the tickets it has already sold.")
    void loweredCapacityRefusesNewClaims() {
        int event = createEvent();
        int ticketType = createTicketType(event, 3);
        claim(event, ticketType, newKey(), buyer("Ama Mensah")).then().spec(ApiResponses.newClaim());
        claim(event, ticketType, newKey(), buyer("Kofi Boateng")).then().spec(ApiResponses.newClaim());

        changeCapacity(event, ticketType, 1);

        claim(event, ticketType, newKey(), buyer("Esi Owusu"))
        .then()
                .spec(ApiResponses.soldOut());
    }

    private static void changeCapacity(int event, int ticketType, int capacity) {
        request().body(TestData.ticketType(capacity)).put(TICKET_TYPE, event, ticketType)
                .then().spec(ApiResponses.ticketType(200)).body("capacity", equalTo(capacity));
    }
}
