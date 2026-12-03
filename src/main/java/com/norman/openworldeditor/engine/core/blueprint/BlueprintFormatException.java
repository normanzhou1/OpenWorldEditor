package com.norman.openworldeditor.engine.core.blueprint;

import java.io.IOException;

/**
 * Thrown when a byte stream is not a well-formed {@code .indbp} blueprint, or when a blueprint
 * cannot be written at all.
 *
 * <p>Every message carries the field or offset that failed: a blueprint that refuses to load must
 * say <em>why</em>. Silently degrading to an empty blueprint is the one behaviour that is never
 * acceptable — it would turn a format regression into silent data loss.
 */
public class BlueprintFormatException extends IOException {

    public BlueprintFormatException(String message) {
        super(message);
    }

    public BlueprintFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
