package com.tryouraitools.einvoice;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class EinvoiceApiClient {

    public static final String VALIDATE_API_URL = "https://einvoice-api.tryouraitools.com/v1/validate/peppol-en16931";
    public static final String KEY_CLAIM_API_URL = "https://einvoice-api.tryouraitools.com/v1/keys/claim";

    private static final Pattern CHECKOUT_ID_EXACT = Pattern.compile("^ch_[A-Za-z0-9_-]{6,120}$");
    private static final Pattern CHECKOUT_ID_QUERY = Pattern.compile("[?&]checkout_?id=(ch_[A-Za-z0-9_-]{6,120})", Pattern.CASE_INSENSITIVE);
    private static final Pattern CHECKOUT_ID_PATH = Pattern.compile("/(ch_[A-Za-z0-9_-]{6,120})(?:[/?#]|$)");
    private static final Pattern JSON_API_KEY = Pattern.compile("\"apiKey\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern JSON_TIER = Pattern.compile("\"tier\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern JSON_ERROR = Pattern.compile("\"error\"\\s*:\\s*\"([^\"]+)\"");

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(12))
            .build();

    private EinvoiceApiClient() {}

    public static final class LiveResult {
        public final int statusCode;
        public final boolean quotaExceeded;
        public final String remainingHeader;
        public final String body;

        public LiveResult(int statusCode, boolean quotaExceeded, String remainingHeader, String body) {
            this.statusCode = statusCode;
            this.quotaExceeded = quotaExceeded;
            this.remainingHeader = remainingHeader;
            this.body = body;
        }
    }

    public static final class ClaimResult {
        public final boolean ok;
        public final String apiKey;
        public final String tier;
        public final String errorMessage;

        public ClaimResult(boolean ok, String apiKey, String tier, String errorMessage) {
            this.ok = ok;
            this.apiKey = apiKey;
            this.tier = tier;
            this.errorMessage = errorMessage;
        }
    }

    public static String extractCheckoutId(String rawInput) {
        if (rawInput == null) return null;
        String trimmed = rawInput.trim();
        if (trimmed.isEmpty()) return null;
        if (CHECKOUT_ID_EXACT.matcher(trimmed).matches()) return trimmed;
        Matcher q = CHECKOUT_ID_QUERY.matcher(trimmed);
        if (q.find()) return q.group(1);
        Matcher p = CHECKOUT_ID_PATH.matcher(trimmed);
        if (p.find()) return p.group(1);
        return null;
    }

    public static LiveResult validateLive(String invoiceXml, String bearerKey) throws Exception {
        String payload = "{\"invoiceXml\":\"" + EinvoiceXmlValidator.jsonEscape(invoiceXml) + "\"}";
        HttpRequest.Builder req = HttpRequest.newBuilder()
                .uri(URI.create(VALIDATE_API_URL))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .header("User-Agent", "jetbrains-eu-einvoice-xml-validator/1.0.0")
                .POST(HttpRequest.BodyPublishers.ofString(payload));
        if (bearerKey != null && !bearerKey.isBlank()) {
            req.header("Authorization", "Bearer " + bearerKey.trim());
        }
        HttpResponse<String> resp = HTTP.send(req.build(), HttpResponse.BodyHandlers.ofString());
        int code = resp.statusCode();
        String rem = resp.headers().firstValue("x-ratelimit-remaining").orElse("");
        return new LiveResult(code, code == 402 || code == 429, rem, resp.body() == null ? "" : resp.body());
    }

    public static ClaimResult claimKey(String rawCheckoutId) throws Exception {
        String checkoutId = extractCheckoutId(rawCheckoutId);
        if (checkoutId == null) {
            return new ClaimResult(false, null, null, "Invalid Creem checkout ID. Paste a ch_... checkout ID or Bearer key.");
        }
        String payload = "{\"checkout_id\":\"" + EinvoiceXmlValidator.jsonEscape(checkoutId) + "\"}";
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(KEY_CLAIM_API_URL))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("User-Agent", "jetbrains-eu-einvoice-xml-validator/1.0.0")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        String body = resp.body() == null ? "" : resp.body();
        Matcher keyM = JSON_API_KEY.matcher(body);
        if (resp.statusCode() == 200 && keyM.find()) {
            Matcher tierM = JSON_TIER.matcher(body);
            String tier = tierM.find() ? tierM.group(1) : "starter_pass";
            return new ClaimResult(true, keyM.group(1), tier, null);
        }
        Matcher errM = JSON_ERROR.matcher(body);
        String err = errM.find() ? errM.group(1) : ("HTTP_" + resp.statusCode());
        return new ClaimResult(false, null, null, "Activation failed (" + err + ")");
    }
}
