package com.rentmate.ingestion;

import com.rentmate.ingestion.IngestionModels.FetchBatchResult;
import com.rentmate.ingestion.IngestionModels.FetchCursor;
import com.rentmate.ingestion.IngestionModels.NormalizedExternalListing;
import com.rentmate.ingestion.IngestionModels.SourceCapabilities;
import com.rentmate.ingestion.IngestionModels.SourceHealth;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import org.springframework.stereotype.Component;

@Component
public class FacebookPublicLlmConnector implements ListingSourceConnector {

    private final LlmPublicWebConnector delegate;

    public FacebookPublicLlmConnector(LlmPublicWebConnector delegate) {
        this.delegate = delegate;
    }

    @Override
    public String providerType() {
        return "FACEBOOK_PUBLIC_LLM";
    }

    @Override
    public SourceCapabilities capabilities() {
        return delegate.capabilities();
    }

    @Override
    public FetchBatchResult fetch(
            SourceProviderDocument provider,
            SourceConnectionDocument connection,
            FetchCursor cursor,
            int pageSize) {
        return delegate.fetch(provider, connection, cursor, pageSize);
    }

    @Override
    public NormalizedExternalListing normalize(SourceRecord record, SourceProviderDocument provider) {
        return delegate.normalize(record, provider);
    }

    @Override
    public SourceHealth health(
            SourceProviderDocument provider, SourceConnectionDocument connection) {
        return new SourceHealth(provider.isEnabled(), "READY", "Public Facebook LLM extractor ready.");
    }
}
