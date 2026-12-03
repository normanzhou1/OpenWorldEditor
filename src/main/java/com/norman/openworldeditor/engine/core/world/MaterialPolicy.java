package com.norman.openworldeditor.engine.core.world;

/**
 * Material sourcing rule for world edits (ADR-0013 / INVS §14).
 *
 * <p>Creative sessions use {@link #UNLIMITED}; future survival editing will consume and refund via
 * {@link #INVENTORY_SOURCED}.
 */
public enum MaterialPolicy {
    UNLIMITED,
    INVENTORY_SOURCED
}
