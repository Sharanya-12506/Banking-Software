package com.banklab.calculator.time;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The one "now" for business data across ManiVault: the FD service's business clock
 * (GET /business-clock, port 8081), which is the real clock plus an offset that only
 * grows. Moving the business date forward starts the new day at 00:00:00 and it ticks
 * on from there; every date and timestamp written here follows it.
 *
 * <p>Static so JPA callbacks can use it. A daemon thread re-reads the clock every few
 * seconds; until the first read succeeds (FD service down) it is the real clock. Override the URL with the BUSINESS_CLOCK_URL environment variable. Security
 * timers (JWT expiry, OTPs, login lockouts) deliberately stay on the real clock.
 */
public final class BusinessTime {

    private static final String URL = System.getenv().getOrDefault("BUSINESS_CLOCK_URL",
            "http://localhost:8081/business-clock");
    private static final long REFRESH_MS = 3000;
    private static final Pattern DATE_TIME = Pattern.compile("\"businessDateTime\"\\s*:\\s*\"([^\"]+)\"");
    /** Ignore offset changes smaller than this: they're request latency, not a clock move. */
    private static final long JITTER_MS = 1000;

    private static volatile long offsetMs;
    private static volatile boolean started;

    private BusinessTime() {
    }

    /** Business date and time: the real time plus the FD clock's offset (zero while it can't be read). */
    public static LocalDateTime now() {
        start();
        return LocalDateTime.now().plus(offsetMs, ChronoUnit.MILLIS);
    }

    /** The calendar date on the business clock. */
    public static LocalDate today() {
        return now().toLocalDate();
    }

    public static OffsetDateTime offsetNow() {
        LocalDateTime now = now();
        return now.atOffset(ZoneId.systemDefault().getRules().getOffset(now));
    }

    private static void start() {
        if (started) {
            return;
        }
        synchronized (BusinessTime.class) {
            if (started) {
                return;
            }
            started = true;
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
            refresh(http);
            Thread t = new Thread(() -> {
                while (true) {
                    try {
                        Thread.sleep(REFRESH_MS);
                    } catch (InterruptedException e) {
                        return;
                    }
                    refresh(http);
                }
            }, "business-clock");
            t.setDaemon(true);
            t.start();
        }
    }

    private static void refresh(HttpClient http) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            Matcher m = DATE_TIME.matcher(res.body());
            if (res.statusCode() == 200 && m.find()) {
                long offset = ChronoUnit.MILLIS.between(LocalDateTime.now(), LocalDateTime.parse(m.group(1)));
                if (Math.abs(offset - offsetMs) >= JITTER_MS) {
                    offsetMs = offset;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // FD service not reachable: keep the last known date (system date if none yet)
        }
    }
}
