package com.frontline.tickets.apitest;

import static com.frontline.tickets.apitest.support.ApiRequests.CLAIMS;
import static com.frontline.tickets.apitest.support.ApiRequests.IDEMPOTENCY_KEY;
import static com.frontline.tickets.apitest.support.TestData.buyer;
import static com.frontline.tickets.apitest.support.TestData.newKey;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import com.frontline.tickets.apitest.support.ApiResponses;
import com.frontline.tickets.apitest.support.ApiTestBase;
import com.frontline.tickets.apitest.support.ConcurrentRequests;
import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.restassured.response.Response;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Proves that an event never sells more tickets than its capacity. */
@DisplayName("Claims: sold out")
class ClaimSoldOutTest extends ApiTestBase {

    @Test
    @Severity(SeverityLevel.CRITICAL)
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
    @Description("20 buyers compete for 3 tickets at the same moment. Exactly 3 may succeed. This is repeated "
            + "10 times with new tickets, because one attempt can miss a timing defect. Every round must pass. "
            + "Even so, a pass does not rule out every race condition.")
    void simultaneousClaimsNeverOversell() {
        int event = createEvent();
        for (int round = 1; round <= 10; round++) {
            Allure.step("Round " + round + ": 20 buyers claim 3 new tickets, and exactly 3 succeed",
                    () -> assertNeverOversold(event, 20, 3));
        }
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

        claim(event, ticketType, newKey(), buyer("Esi Owusu")).then().spec(ApiResponses.soldOut());
    }

    private void assertNeverOversold(int event, int buyers, int capacity) throws Exception {
        int ticketType = createTicketType(event, capacity);
        List<Response> responses = ConcurrentRequests.sendTogether(buyers, (request, number) ->
                request.header(IDEMPOTENCY_KEY, newKey()).body(buyer("Buyer " + number))
                        .post(CLAIMS, event, ticketType));

        List<Response> issued = responses.stream().filter(response -> response.statusCode() == 201).toList();
        List<Response> refused = responses.stream().filter(response -> response.statusCode() != 201).toList();
        assertThat("tickets issued, from responses " + responses.stream().map(Response::statusCode).toList(),
                issued, hasSize(capacity));
        issued.forEach(response -> response.then().spec(ApiResponses.newClaim()));
        refused.forEach(response -> response.then().spec(ApiResponses.soldOut()));
        assertThat("different claims issued",
                issued.stream().map(response -> response.<Integer>path("id")).distinct().count(),
                equalTo((long) capacity));
    }
}
