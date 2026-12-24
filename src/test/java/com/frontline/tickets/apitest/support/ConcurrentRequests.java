package com.frontline.tickets.apitest.support;

import io.qameta.allure.Allure;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;

/** Sends requests at the same moment, using a barrier rather than timed waits. */
public final class ConcurrentRequests {

    // The start must time out first, so that its message is the one reported.
    private static final int START_TIMEOUT_SECONDS = 30;
    private static final int RESPONSE_TIMEOUT_SECONDS = 60;

    private ConcurrentRequests() {
    }

    /** Sends {@code count} requests together. {@code send} receives a prepared request and its number, from 1. */
    public static List<Response> sendTogether(int count, BiFunction<RequestSpecification, Integer, Response> send)
            throws Exception {
        CyclicBarrier start = new CyclicBarrier(count);
        ExecutorService pool = Executors.newFixedThreadPool(count);
        try {
            List<Future<Response>> pending = new ArrayList<>();
            for (int i = 1; i <= count; i++) {
                int number = i;
                pending.add(pool.submit(() -> {
                    RequestSpecification request = ApiRequests.unrecordedRequest();
                    awaitStart(start);
                    return send.apply(request, number);
                }));
            }
            List<Response> responses = new ArrayList<>();
            for (Future<Response> response : pending) {
                responses.add(responseOf(response, responses.size() + 1, count));
            }
            attachToReport(responses);
            return responses;
        } finally {
            pool.shutdownNow();
        }
    }

    private static void awaitStart(CyclicBarrier start) throws InterruptedException {
        try {
            start.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException | BrokenBarrierException e) {
            throw new IllegalStateException("not sent, because the " + start.getParties()
                    + " requests were not all ready to start within " + START_TIMEOUT_SECONDS + " seconds", e);
        }
    }

    /** Reports which request failed and why, instead of the {@link ExecutionException} that hides the cause. */
    private static Response responseOf(Future<Response> response, int number, int count) throws InterruptedException {
        String request = "Simultaneous request " + number + " of " + count;
        try {
            return response.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new IllegalStateException(request + " failed: " + e.getCause(), e.getCause());
        } catch (TimeoutException e) {
            throw new IllegalStateException(
                    request + " got no response within " + RESPONSE_TIMEOUT_SECONDS + " seconds", e);
        }
    }

    private static void attachToReport(List<Response> responses) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < responses.size(); i++) {
            Response response = responses.get(i);
            text.append("Request ").append(i + 1).append(": ").append(response.statusLine()).append('\n')
                    .append(response.headers()).append('\n')
                    .append(response.asString()).append("\n\n");
        }
        Allure.attachment("Responses to " + responses.size() + " simultaneous requests", text.toString());
    }
}
