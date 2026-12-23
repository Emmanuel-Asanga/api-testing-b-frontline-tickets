package com.frontline.tickets.apitest.support;

import io.qameta.allure.Allure;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

/** Sends requests at the same moment, using a barrier rather than timed waits. */
public final class ConcurrentRequests {

    private static final int TIMEOUT_SECONDS = 60;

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
                    start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    return send.apply(request, number);
                }));
            }
            List<Response> responses = new ArrayList<>();
            for (Future<Response> response : pending) {
                responses.add(response.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            attachToReport(responses);
            return responses;
        } finally {
            pool.shutdownNow();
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
