package com.rentmate.ingestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.common.crypto.TokenHashUtil;
import com.rentmate.ingestion.IngestionModels.FetchBatchResult;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Fetches publicly accessible web pages (without bypassing auth, paywalls, or anti-bot walls)
 * and calls the AI service LLM extractor to turn public posts into structured listings
 * with external post links and contact details.
 */
@Service
public class ExternalWebLlmService {

    private static final Logger log = LoggerFactory.getLogger(ExternalWebLlmService.class);
    private static final Pattern LINK_PATTERN =
            Pattern.compile("<a\\s[^>]*href\\s*=\\s*[\"']([^\"'#]+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern META_DESC_PATTERN =
            Pattern.compile(
                    "<meta[^>]+(?:name|property)\\s*=\\s*[\"'](?:description|og:title|og:description)[\"'][^>]+content\\s*=\\s*[\"']([^\"']+)[\"']",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern LD_JSON_PATTERN =
            Pattern.compile(
                    "<script[^>]+type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>",
                    Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private final ExternalUrlGuard urlGuard;
    private final ObjectMapper objectMapper;
    private final String aiServiceUrl;
    private final HttpClient httpClient;

    public ExternalWebLlmService(
            ExternalUrlGuard urlGuard,
            ObjectMapper objectMapper,
            @Value("${rentmate.ai-service.url:http://localhost:8000}") String aiServiceUrl) {
        this.urlGuard = urlGuard;
        this.objectMapper = objectMapper;
        this.aiServiceUrl = aiServiceUrl.endsWith("/") ? aiServiceUrl.substring(0, aiServiceUrl.length() - 1) : aiServiceUrl;
        this.httpClient =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(8))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
    }

    public FetchBatchResult fetchPublicPageAndExtract(
            String pageUrl, String sourceName) {
        URI safeUri = urlGuard.validateSafeUrl(pageUrl);
        try {
            HttpRequest req =
                    HttpRequest.newBuilder(safeUri)
                            .timeout(Duration.ofSeconds(15))
                            .header(
                                    "User-Agent",
                                    "RentMateAI-PublicAggregator/1.0 (+https://rentmate.local)")
                            .header("Accept", "text/html, application/xhtml+xml, application/xml, text/plain")
                            .GET()
                            .build();
            HttpResponse<String> response =
                    httpClient.send(req, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 429) {
                return new FetchBatchResult(
                        List.of(), null, true, "RATE_LIMITED", "External website returned HTTP 429.");
            }
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                return new FetchBatchResult(
                        List.of(),
                        null,
                        false,
                        "LOGIN_OR_ANTIBOT_REQUIRED",
                        "External website returned HTTP "
                                + response.statusCode()
                                + " (login or access restriction). Do not bypass access controls; use a public feed or paste public post text manually.");
            }
            if (response.statusCode() >= 400) {
                return new FetchBatchResult(
                        List.of(),
                        null,
                        false,
                        "HTTP_" + response.statusCode(),
                        "External website returned HTTP " + response.statusCode());
            }

            String body = response.body() != null ? response.body() : "";
            String lower = body.toLowerCase(Locale.ROOT);
            if (lower.contains("log in to facebook")
                    || lower.contains("you must log in to continue")
                    || lower.contains("cf-turnstile")
                    || lower.contains("verify you are human")
                    || lower.contains("g-recaptcha")) {
                return new FetchBatchResult(
                        List.of(),
                        null,
                        false,
                        "LOGIN_OR_ANTIBOT_REQUIRED",
                        "Target page is behind a login wall or anti-bot verification. Paste publicly visible post text directly in the Admin LLM Text Importer instead.");
            }

            String visibleBodyOnly = stripVisibleBodyOnly(body);
            String host = safeUri.getHost() != null ? safeUri.getHost().toLowerCase(Locale.ROOT) : "";
            boolean hasLdJson = LD_JSON_PATTERN.matcher(body).find();
            if ((host.endsWith("facebook.com") || host.endsWith("fb.com"))
                    && visibleBodyOnly.length() < 150
                    && !hasLdJson) {
                return new FetchBatchResult(
                        List.of(),
                        null,
                        false,
                        "FACEBOOK_FEED_REQUIRES_SESSION",
                        "Facebook did not include group/page feed posts in unauthenticated HTTP HTML (only the group header was returned). Please copy & paste the visible posts + post URL into 'Instant LLM Import from Pasted Facebook / External Posts', or connect a public RSS/JSON feed or public HTML classifieds URL.");
            }

            String extractedText = htmlToReadableText(body, safeUri);
            if (extractedText.isBlank() || extractedText.length() < 20) {
                return new FetchBatchResult(
                        List.of(),
                        null,
                        false,
                        "NO_PUBLIC_CONTENT",
                        "No readable public text was found on the target page.");
            }

            List<SourceRecord> records =
                    extractRecordsFromText(extractedText, safeUri.toString(), sourceName);
            return new FetchBatchResult(records, null, false, null, null);
        } catch (Exception ex) {
            return new FetchBatchResult(
                    List.of(), null, false, "WEB_FETCH_ERROR", ex.getMessage());
        }
    }

    public List<SourceRecord> extractRecordsFromText(
            String rawText, String sourceUrl, String sourceName) throws Exception {
        String normalizedText = rawText != null ? rawText.trim() : "";
        if (normalizedText.length() > 28_000) {
            normalizedText = normalizedText.substring(0, 28_000);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rawText", normalizedText);
        if (sourceUrl != null && !sourceUrl.isBlank()) {
            payload.put("sourceUrl", sourceUrl.trim());
        }
        if (sourceName != null && !sourceName.isBlank()) {
            payload.put("sourceName", sourceName.trim());
        }

        String jsonBody = objectMapper.writeValueAsString(payload);
        HttpRequest aiReq =
                HttpRequest.newBuilder(URI.create(aiServiceUrl + "/api/v1/ai/ingestion/extract-posts"))
                        .version(HttpClient.Version.HTTP_1_1)
                        .timeout(Duration.ofSeconds(30))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                        .build();

        HttpResponse<String> aiResp =
                httpClient.send(aiReq, HttpResponse.BodyHandlers.ofString());
        if (aiResp.statusCode() >= 400) {
            throw new IllegalStateException(
                    "AI extraction service returned HTTP "
                            + aiResp.statusCode()
                            + ": "
                            + (aiResp.body() != null && aiResp.body().length() > 200
                                    ? aiResp.body().substring(0, 200)
                                    : aiResp.body()));
        }

        JsonNode root = objectMapper.readTree(aiResp.body());
        JsonNode postsNode = root.path("data").path("posts");
        if (!postsNode.isArray()) {
            return List.of();
        }

        List<SourceRecord> records = new ArrayList<>();
        Instant now = Instant.now();
        for (JsonNode post : postsNode) {
            String title = textOrNull(post, "title");
            if (title == null) {
                title = "Rental listing";
            }
            String desc = textOrNull(post, "description");
            String postUrl = textOrNull(post, "externalPostUrl");
            if (postUrl != null && !isHumanPostUrl(postUrl)) {
                postUrl = null;
            }
            if (postUrl == null && sourceUrl != null && !sourceUrl.isBlank()) {
                postUrl = sourceUrl.trim();
            }

            Long rentMajor = longOrNull(post, "rentMajor");
            Long rentMinor = rentMajor != null ? rentMajor * 100L : null;

            List<String> amenities = new ArrayList<>();
            if (post.has("amenities") && post.get("amenities").isArray()) {
                for (JsonNode a : post.get("amenities")) {
                    if (a.isTextual()) amenities.add(a.asText());
                }
            }

            LocalDate availableFrom = null;
            String availStr = textOrNull(post, "availableFrom");
            if (availStr != null) {
                try {
                    availableFrom = LocalDate.parse(availStr);
                } catch (Exception ignored) {}
            }

            Map<String, Object> metadata = new LinkedHashMap<>();
            putIfPresent(metadata, "contactPhone", textOrNull(post, "contactPhone"));
            putIfPresent(metadata, "contactWhatsapp", textOrNull(post, "contactWhatsapp"));
            putIfPresent(metadata, "contactEmail", textOrNull(post, "contactEmail"));
            putIfPresent(metadata, "contactName", textOrNull(post, "contactName"));
            putIfPresent(metadata, "contactHandle", textOrNull(post, "contactHandle"));
            putIfPresent(metadata, "otherContactInfo", textOrNull(post, "otherContactInfo"));
            putIfPresent(metadata, "bhk", textOrNull(post, "bhk"));
            putIfPresent(metadata, "tenantPreference", textOrNull(post, "tenantPreference"));
            putIfPresent(metadata, "externalPostUrl", postUrl);
            metadata.put("postedOnBehalfOfAdmin", true);

            if (post.has("depositMajor") && post.get("depositMajor").isNumber()) {
                metadata.put("depositMinor", post.get("depositMajor").asLong() * 100L);
            }
            if (post.has("setupCostMajor") && post.get("setupCostMajor").isNumber()) {
                metadata.put("setupCostMajor", post.get("setupCostMajor").asLong());
            }
            if (post.has("maintenanceMonthlyMajor")
                    && post.get("maintenanceMonthlyMajor").isNumber()) {
                metadata.put(
                        "maintenanceMonthlyMajor", post.get("maintenanceMonthlyMajor").asLong());
            }
            if (post.has("maidAvailable") && post.get("maidAvailable").isBoolean()) {
                metadata.put("maidAvailable", post.get("maidAvailable").asBoolean());
            }
            if (post.has("maidCostMonthlyMajor") && post.get("maidCostMonthlyMajor").isNumber()) {
                metadata.put("maidCostMonthlyMajor", post.get("maidCostMonthlyMajor").asLong());
            }
            if (post.has("cookAvailable") && post.get("cookAvailable").isBoolean()) {
                metadata.put("cookAvailable", post.get("cookAvailable").asBoolean());
            }
            if (post.has("cookCostMonthlyMajor") && post.get("cookCostMonthlyMajor").isNumber()) {
                metadata.put("cookCostMonthlyMajor", post.get("cookCostMonthlyMajor").asLong());
            }
            if (post.has("houseRules") && post.get("houseRules").isArray()) {
                List<String> rules = new ArrayList<>();
                for (JsonNode r : post.get("houseRules")) {
                    if (r.isTextual()) rules.add(r.asText());
                }
                if (!rules.isEmpty()) metadata.put("houseRules", rules);
            }
            if (post.has("confidence") && post.get("confidence").isNumber()) {
                metadata.put("confidence", post.get("confidence").asDouble());
            }

            String extId =
                    TokenHashUtil.sha256Hex(
                            (postUrl != null ? postUrl : "")
                                    + "|"
                                    + title
                                    + "|"
                                    + (rentMinor != null ? rentMinor : 0L)
                                    + "|"
                                    + textOrNull(post, "contactPhone"));
            String payloadHash = TokenHashUtil.sha256Hex(post.toString());

            records.add(
                    new SourceRecord(
                            extId,
                            postUrl,
                            title,
                            desc,
                            textOrNull(post, "cityName"),
                            textOrNull(post, "localityName"),
                            textOrNull(post, "stateName"),
                            null,
                            "IN",
                            rentMinor,
                            null,
                            "INR",
                            textOrNull(post, "listingType"),
                            textOrNull(post, "propertyType"),
                            textOrNull(post, "furnishing"),
                            amenities,
                            availableFrom,
                            null,
                            null,
                            now,
                            now,
                            payloadHash,
                            metadata));
        }
        return records;
    }

    String htmlToReadableText(String html, URI baseUri) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Set<String> postLinks = new LinkedHashSet<>();
        Matcher lm = LINK_PATTERN.matcher(html);
        while (lm.find() && postLinks.size() < 25) {
            String rawHref = lm.group(1).trim().replace("&amp;", "&");
            String resolvedHref = null;
            if (rawHref.startsWith("http")) {
                resolvedHref = rawHref;
            } else if (rawHref.startsWith("/")) {
                try {
                    resolvedHref = baseUri.resolve(rawHref).toString();
                } catch (Exception ignored) {}
            }
            if (resolvedHref != null
                    && isHumanPostUrl(resolvedHref)
                    && (resolvedHref.contains("/posts/")
                            || resolvedHref.contains("permalink")
                            || resolvedHref.contains("pfbid")
                            || resolvedHref.contains("rent")
                            || resolvedHref.contains("flat")
                            || resolvedHref.contains("room")
                            || resolvedHref.contains("bhk")
                            || resolvedHref.contains("listing"))) {
                postLinks.add(resolvedHref);
            }
        }

        String stripped = stripVisibleBodyOnly(html);

        List<String> ldJsonSnippets = new ArrayList<>();
        Matcher ldm = LD_JSON_PATTERN.matcher(html);
        while (ldm.find() && ldJsonSnippets.size() < 10) {
            String block = ldm.group(1).trim();
            if (!block.isBlank()) {
                ldJsonSnippets.add(block.length() > 3000 ? block.substring(0, 3000) : block);
            }
        }
        if (!ldJsonSnippets.isEmpty()) {
            stripped += "\n\nStructured listings data:\n" + String.join("\n", ldJsonSnippets);
        }

        List<String> metaSnippets = new ArrayList<>();
        Matcher mm = META_DESC_PATTERN.matcher(html);
        while (mm.find() && metaSnippets.size() < 6) {
            String val = mm.group(1).trim();
            if (!val.isBlank()) {
                metaSnippets.add(val);
            }
        }
        if (!metaSnippets.isEmpty() && stripped.length() >= 80) {
            stripped = String.join("\n", metaSnippets) + "\n\n" + stripped;
        }
        if (!postLinks.isEmpty()) {
            stripped += "\n\nDiscovered post links:\n" + String.join("\n", postLinks);
        }
        return stripped;
    }

    String stripVisibleBodyOnly(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        return html.replaceAll("(?is)<script[^>]*>.*?</script>", " ")
                .replaceAll("(?is)<style[^>]*>.*?</style>", " ")
                .replaceAll("(?is)<noscript[^>]*>.*?</noscript>", " ")
                .replaceAll("(?is)<head[^>]*>.*?</head>", " ")
                .replaceAll("(?i)<br\\s*/?>|</p>|</div>|</li>|</article>|</h[1-6]>", "\n")
                .replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&#8377;", "₹")
                .replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    boolean isHumanPostUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return false;
        }
        for (String blocked :
                List.of(
                        "graph.facebook.com",
                        "oembed",
                        "fbcdn.net",
                        "l.facebook.com/l.php",
                        "/login",
                        "/sharer",
                        "/policies",
                        "/privacy",
                        "doubleclick.net",
                        "googlesyndication",
                        ".css",
                        ".js",
                        ".json",
                        ".xml",
                        ".png",
                        ".jpg",
                        ".jpeg",
                        ".svg",
                        ".woff")) {
            if (lower.contains(blocked)) {
                return false;
            }
        }
        return true;
    }

    private String textOrNull(JsonNode node, String field) {
        if (!node.has(field) || node.get(field).isNull()) return null;
        String val = node.get(field).asText("").trim();
        return val.isEmpty() ? null : val;
    }

    private Long longOrNull(JsonNode node, String field) {
        if (!node.has(field) || !node.get(field).isNumber()) return null;
        return node.get(field).asLong();
    }

    private void putIfPresent(Map<String, Object> map, String key, Object val) {
        if (val != null) {
            map.put(key, val);
        }
    }
}
