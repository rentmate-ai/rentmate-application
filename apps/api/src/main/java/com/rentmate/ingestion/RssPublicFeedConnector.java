package com.rentmate.ingestion;

import com.rentmate.common.crypto.TokenHashUtil;
import com.rentmate.ingestion.IngestionModels.FetchBatchResult;
import com.rentmate.ingestion.IngestionModels.FetchCursor;
import com.rentmate.ingestion.IngestionModels.NormalizedExternalListing;
import com.rentmate.ingestion.IngestionModels.SourceCapabilities;
import com.rentmate.ingestion.IngestionModels.SourceHealth;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

@Component
public class RssPublicFeedConnector implements ListingSourceConnector {

    private final ExternalNormalizationService normalizationService;
    private final ExternalUrlGuard urlGuard;
    private final HttpClient httpClient;

    public RssPublicFeedConnector(
            ExternalNormalizationService normalizationService, ExternalUrlGuard urlGuard) {
        this.normalizationService = normalizationService;
        this.urlGuard = urlGuard;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public String providerType() {
        return "RSS_FEED";
    }

    @Override
    public SourceCapabilities capabilities() {
        return new SourceCapabilities(false, true, false);
    }

    @Override
    public FetchBatchResult fetch(
            SourceProviderDocument provider,
            SourceConnectionDocument connection,
            FetchCursor cursor,
            int pageSize) {
        URI safeUri = urlGuard.validateSafeUrl(provider.getFeedUrl());
        try {
            HttpRequest request =
                    HttpRequest.newBuilder(safeUri)
                            .timeout(Duration.ofSeconds(10))
                            .header("Accept", "application/rss+xml, application/xml, text/xml")
                            .GET()
                            .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 429) {
                return new FetchBatchResult(List.of(), null, true, "RATE_LIMITED", "Feed returned 429");
            }
            if (response.statusCode() >= 400) {
                return new FetchBatchResult(
                        List.of(),
                        null,
                        false,
                        "HTTP_" + response.statusCode(),
                        "Feed returned HTTP " + response.statusCode());
            }
            return parseRssXml(response.body(), pageSize);
        } catch (Exception ex) {
            return new FetchBatchResult(List.of(), null, false, "RSS_FETCH_ERROR", ex.getMessage());
        }
    }

    public FetchBatchResult parseRssXml(String xml, int pageSize) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);

        Document doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        NodeList items = doc.getElementsByTagName("item");
        List<SourceRecord> records = new ArrayList<>();
        for (int i = 0; i < Math.min(items.getLength(), pageSize); i++) {
            Element el = (Element) items.item(i);
            String title = text(el, "title");
            String link = text(el, "link");
            String guid = text(el, "guid");
            String desc = text(el, "description");
            String extId = guid != null ? guid : link;
            records.add(
                    new SourceRecord(
                            extId,
                            link,
                            title,
                            desc,
                            null,
                            null,
                            null,
                            null,
                            "IN",
                            null,
                            null,
                            "INR",
                            null,
                            null,
                            null,
                            List.of(),
                            null,
                            null,
                            null,
                            Instant.now(),
                            Instant.now(),
                            TokenHashUtil.sha256Hex((title != null ? title : "") + "|" + (link != null ? link : "")),
                            Map.of()));
        }
        return new FetchBatchResult(records, null, false, null, null);
    }

    @Override
    public NormalizedExternalListing normalize(SourceRecord record, SourceProviderDocument provider) {
        return normalizationService.normalize(record, provider);
    }

    @Override
    public SourceHealth health(
            SourceProviderDocument provider, SourceConnectionDocument connection) {
        if (!provider.isEnabled()) {
            return new SourceHealth(false, "DISABLED", "Source is disabled pending approval.");
        }
        return new SourceHealth(true, "HEALTHY", "Ready");
    }

    private String text(Element parent, String tag) {
        NodeList nodes = parent.getElementsByTagName(tag);
        if (nodes.getLength() == 0) {
            return null;
        }
        String val = nodes.item(0).getTextContent();
        return val != null && !val.isBlank() ? val.trim() : null;
    }
}
