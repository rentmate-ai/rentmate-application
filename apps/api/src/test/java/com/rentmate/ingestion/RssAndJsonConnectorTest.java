package com.rentmate.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.ingestion.IngestionModels.FetchBatchResult;
import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationDtos.LocationType;
import com.rentmate.location.LocationSearchService;
import java.util.List;
import org.junit.jupiter.api.Test;

class RssAndJsonConnectorTest {

    @Test
    void parsesPermittedJsonAndRssAndNormalizesIndianFields() throws Exception {
        LocationSearchService locSearch = mock(LocationSearchService.class);
        when(locSearch.suggest(any(), any(), any(Integer.class)))
                .thenReturn(
                        List.of(
                                new LocationSuggestionDto(
                                        "in-hyd",
                                        LocationType.CITY,
                                        "Hyderabad, Telangana",
                                        "Hyderabad",
                                        "Hyderabad",
                                        "Telangana",
                                        "IN",
                                        null,
                                        17.385,
                                        78.4867,
                                        0.9,
                                        "LOCAL_INDEX")));

        ExternalNormalizationService norm = new ExternalNormalizationService(locSearch);
        ExternalUrlGuard guard = new ExternalUrlGuard();

        SourceProviderDocument provider = new SourceProviderDocument();
        provider.setId("p1");
        provider.setProviderCode("partner-1");
        provider.setDisplayName("Partner One");

        JsonPartnerFeedConnector jsonConnector =
                new JsonPartnerFeedConnector(new ObjectMapper(), norm, guard);
        String jsonPayload =
                """
                {
                  "items": [
                    {
                      "id": "ext-101",
                      "url": "https://partner.example.com/listings/101",
                      "title": "Furnished Private Room in Gachibowli",
                      "description": "Walking distance to IT park with Wi-Fi and power backup",
                      "city": "Hyderabad",
                      "locality": "Gachibowli",
                      "rentInr": 16000,
                      "currency": "INR",
                      "listingType": "PRIVATE_ROOM",
                      "furnishing": "FURNISHED"
                    }
                  ],
                  "nextCursor": "cursor-2"
                }
                """;
        FetchBatchResult jsonBatch = jsonConnector.parseJsonPayload(jsonPayload, 10);
        assertThat(jsonBatch.records()).hasSize(1);
        assertThat(jsonBatch.nextCursor()).isEqualTo("cursor-2");
        var normalizedJson = jsonConnector.normalize(jsonBatch.records().get(0), provider);
        assertThat(normalizedJson.rentMinor()).isEqualTo(1600000L);
        assertThat(normalizedJson.confidence()).isGreaterThanOrEqualTo(0.85);

        RssPublicFeedConnector rssConnector = new RssPublicFeedConnector(norm, guard);
        String rssXml =
                """
                <rss version="2.0">
                  <channel>
                    <item>
                      <guid>rss-202</guid>
                      <title>Private room in Hyderabad Rs 14,500</title>
                      <link>https://publicfeed.example.com/item/202</link>
                      <description>Semi-furnished single room near HITEC City</description>
                    </item>
                  </channel>
                </rss>
                """;
        FetchBatchResult rssBatch = rssConnector.parseRssXml(rssXml, 10);
        assertThat(rssBatch.records()).hasSize(1);
        var normalizedRss = rssConnector.normalize(rssBatch.records().get(0), provider);
        assertThat(normalizedRss.rentMinor()).isEqualTo(1450000L);
        assertThat(normalizedRss.cityName()).isEqualTo("Hyderabad");
    }
}
