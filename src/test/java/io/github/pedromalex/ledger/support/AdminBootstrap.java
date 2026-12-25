package io.github.pedromalex.ledger.support;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The bootstrap token works once per database, and every integration test shares one database. So the
 * first bootstrap happens here, once per run, as a race of {@link #CONTENDERS} simultaneous calls: the
 * race is itself the proof that the token works only once, and the winner's key is the administrator
 * key every test class uses.
 */
public final class AdminBootstrap {

    public static final int CONTENDERS = 8;

    private static final Pattern API_KEY = Pattern.compile("\"apiKey\":\"(plk_[A-Za-z0-9_-]{43})\"");

    private static List<HttpResponse<String>> race;

    private AdminBootstrap() {
    }

    /** Every answer of the first bootstrap race, in no particular order. */
    public static synchronized List<HttpResponse<String>> race(int port) throws Exception {
        if (race == null) {
            race = runRace(port);
        }
        return race;
    }

    public static String adminApiKey(int port) throws Exception {
        HttpResponse<String> winner = race(port).stream()
                .filter(response -> response.statusCode() == 201)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No bootstrap call created the administrator"));
        return apiKeyIn(winner);
    }

    public static String apiKeyIn(HttpResponse<String> response) {
        Matcher matcher = API_KEY.matcher(response.body());
        if (!matcher.find()) {
            throw new AssertionError("No API key in " + response.body());
        }
        return matcher.group(1);
    }

    private static List<HttpResponse<String>> runRace(int port) throws Exception {
        HttpClient http = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/admin/bootstrap"))
                .header("Authorization", "Bearer " + IntegrationTest.BOOTSTRAP_TOKEN)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(CONTENDERS)) {
            List<Future<HttpResponse<String>>> calls = new ArrayList<>();
            for (int i = 0; i < CONTENDERS; i++) {
                calls.add(pool.submit(() -> {
                    start.await();
                    return http.send(request, HttpResponse.BodyHandlers.ofString());
                }));
            }
            start.countDown();
            List<HttpResponse<String>> responses = new ArrayList<>();
            for (Future<HttpResponse<String>> call : calls) {
                responses.add(call.get());
            }
            return List.copyOf(responses);
        }
    }
}
