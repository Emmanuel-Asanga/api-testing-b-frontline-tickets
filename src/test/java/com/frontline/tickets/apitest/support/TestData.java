package com.frontline.tickets.apitest.support;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Valid request bodies. Each call returns a new map, so a test can change only the field it is about. */
public final class TestData {

    public static final String MALFORMED_JSON = "{\"name\": ";

    /** Local date and time without a time zone, as the API expects (contract gap G3). */
    private static final DateTimeFormatter LOCAL_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private TestData() {
    }

    /** An event that starts in one year, so its tickets are on sale. */
    public static Map<String, Object> event() {
        return eventStartingAt(LocalDateTime.now().plusYears(1));
    }

    public static Map<String, Object> eventStartingAt(LocalDateTime startsAt) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", "Harbour Jazz");
        body.put("venue", "Accra Arena");
        body.put("startsAt", startsAt.format(LOCAL_DATE_TIME));
        return body;
    }

    public static Map<String, Object> ticketType(int capacity) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", "Standard");
        body.put("price", 150.25);
        body.put("capacity", capacity);
        return body;
    }

    public static Map<String, Object> buyer(String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("buyerName", name);
        body.put("buyerEmail", name.toLowerCase().replace(' ', '.') + "@example.com");
        return body;
    }

    /**
     * Spoils one field of a valid body. {@code problem} is "missing", "empty" or "blank"; anything else is the
     * invalid value itself, sent as a number if it is one.
     */
    public static void makeInvalid(Map<String, Object> body, String field, String problem) {
        switch (problem) {
            case "missing" -> body.remove(field);
            case "empty" -> body.put(field, "");
            case "blank" -> body.put(field, "   ");
            default -> body.put(field, asValue(problem));
        }
    }

    /** Numbers become a BigDecimal, so they are sent as JSON numbers; anything else stays text. */
    private static Object asValue(String text) {
        return text.matches("-?\\d+(\\.\\d+)?") ? new BigDecimal(text) : text;
    }

    /** A new key means a new purchase; sending the same key again means a retry. */
    public static String newKey() {
        return UUID.randomUUID().toString();
    }
}
