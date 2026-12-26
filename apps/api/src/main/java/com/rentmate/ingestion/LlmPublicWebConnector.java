package com.rentmate.ingestion;

import com.rentmate.ingestion.IngestionModels.FetchBatchResult;
import com.rentmate.ingestion.IngestionModels.FetchCursor;
import com.rentmate.ingestion.IngestionModels.NormalizedExternalListing;
import com.rentmate.ingestion.IngestionModels.SourceCapabilities;
import com.rentmate.ingestion.IngestionModels.SourceHealth;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import org.springframework.stereotype.Component;

@Component
public class LlmPublicWebConnector implements ListingSourceConnector {

    private final ExternalWebLlmService externalWebLlmService;
    private final ExternalNormalizationService normalizationService;

    public LlmPublicWebConnector(
            ExternalWebLlmService externalWebLlmService,
            ExternalNormalizationService normalizationService) {
        this.externalWebLlmService = externalWebLlmService;
        this.normalizationService = normalizationService;
    }

    @Override
    public String providerType() {
        return "PUBLIC_WEB_LLM";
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
        return externalWebLlmService.fetchPublicPageAndExtract(
                provider.getFeedUrl(), provider.getDisplayName());
    }

    @Override
    public NormalizedExternalListing normalize(SourceRecord record, SourceProviderDocument provider) {
        return normalizationService.normalize(record, provider);
    }

    @Override
    public SourceHealth health(
            SourceProviderDocument provider, SourceConnectionDocument connection) {
        return new SourceHealth(provider.isEnabled(), "READY", "Public web LLM extractor ready.");
    }
}
