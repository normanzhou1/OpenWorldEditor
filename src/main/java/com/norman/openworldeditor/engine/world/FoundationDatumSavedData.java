package com.norman.openworldeditor.engine.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Per-dimension world-save persistence for the foundation datum plane height ({@code datumY})
 * and visibility ({@code gridVisible}) so reopening the editor or reloading a save inherits the
 * same datum plane.
 */
public final class FoundationDatumSavedData extends SavedData {

    private static final Codec<FoundationDatumSavedData> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.BOOL.fieldOf("initialized").forGetter(FoundationDatumSavedData::isInitialized),
                    Codec.INT.fieldOf("datum_y").forGetter(FoundationDatumSavedData::datumY),
                    Codec.BOOL.fieldOf("grid_visible").forGetter(FoundationDatumSavedData::isGridVisible)
            ).apply(instance, FoundationDatumSavedData::new));

    public static final SavedDataType<FoundationDatumSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("openworldeditor", "foundation_datum"),
            FoundationDatumSavedData::new,
            CODEC);

    private boolean initialized;
    private int datumY;
    private boolean gridVisible;

    public FoundationDatumSavedData() {
        this(false, 63, false);
    }

    private FoundationDatumSavedData(boolean initialized, int datumY, boolean gridVisible) {
        this.initialized = initialized;
        this.datumY = datumY;
        this.gridVisible = gridVisible;
    }

    public static FoundationDatumSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public boolean isInitialized() {
        return initialized;
    }

    public int datumY() {
        return datumY;
    }

    public boolean isGridVisible() {
        return gridVisible;
    }

    public void update(int datumY, boolean gridVisible) {
        this.initialized = true;
        this.datumY = datumY;
        this.gridVisible = gridVisible;
        setDirty();
    }
}
