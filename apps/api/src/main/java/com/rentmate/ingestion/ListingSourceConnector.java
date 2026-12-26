package com.rentmate.ingestion;

import com.rentmate.ingestion.IngestionModels.FetchBatchResult;
import com.rentmate.ingestion.IngestionModels.FetchCursor;
import com.rentmate.ingestion.IngestionModels.NormalizedExternalListing;
import com.rentmate.ingestion.IngestionModels.SourceCapabilities;
import com.rentmate.ingestion.IngestionModels.SourceHealth;
import com.rentmate.ingestion.IngestionModels.SourceRecord;

public interface ListingSourceConnector {

    String providerType();

    SourceCapabilities capabilities();

    FetchBatchResult fetch(
            SourceProviderDocument provider,
            SourceConnectionDocument connection,
            FetchCursor cursor,
            int pageSize);

    NormalizedExternalListing normalize(SourceRecord record, SourceProviderDocument provider);

    SourceHealth health(SourceProviderDocument provider, SourceConnectionDocument connection);
}
