package com.norman.openworldeditor.engine.core.blueprint;

/**
 * Wire constants of the {@code .indbp} blueprint container.
 *
 * <p>Layout (all integers big-endian):
 *
 * <pre>
 *   [4 B]  magic             "INDB"
 *   [2 B]  formatVersion     uint16, currently {@link #VERSION}
 *   [4 B]  metadataLength    uint32, N
 *   [N B]  metadata          UTF-8 JSON, see {@link BlueprintMetadata}
 *   [4 B]  payloadLength     uint32, M
 *   [M B]  payload           GZIP of the binary body, see {@link BlueprintCodec}
 * </pre>
 *
 * <p>The metadata is deliberately outside the compressed body: a launcher or browser can list a
 * blueprint folder by reading a few hundred bytes instead of inflating every file.
 */
public final class BlueprintFormat {

    /** File extension, including the dot. */
    public static final String EXTENSION = ".indbp";

    /** Magic bytes {@code "INDB"}. */
    public static final byte[] MAGIC = {'I', 'N', 'D', 'B'};

    /** Current format version. Both loaders must keep this in step (see ADR-0001). */
    public static final int VERSION = 1;

    /** Hard cap on the JSON metadata section. */
    public static final int MAX_METADATA_BYTES = 4 * 1024 * 1024;

    /** Hard cap on the decompressed payload. Guards against gzip bombs. */
    public static final int MAX_PAYLOAD_BYTES = 256 * 1024 * 1024;

    /**
     * Hard cap on distinct block states in one blueprint. The index stream spends
     * {@code ceil(log2(palette))} bits per cell, so an absurd palette would also be an absurd
     * memory commitment.
     */
    public static final int MAX_PALETTE_SIZE = 1 << 16;

    private BlueprintFormat() {
    }
}
