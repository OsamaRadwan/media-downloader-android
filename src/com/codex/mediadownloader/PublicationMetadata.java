package com.codex.mediadownloader;

import java.time.Instant;
import java.time.format.DateTimeFormatter;

/** The source's publication instant, represented in UTC without inventing a local zone. */
final class PublicationMetadata {
    private PublicationMetadata() { }

    static String utc(long epochSeconds) {
        return epochSeconds > 0 ? DateTimeFormatter.ISO_INSTANT.format(
            Instant.ofEpochSecond(epochSeconds)) : "";
    }
}
