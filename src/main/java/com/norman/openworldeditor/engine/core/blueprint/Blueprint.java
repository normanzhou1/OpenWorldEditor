package com.norman.openworldeditor.engine.core.blueprint;

import com.norman.openworldeditor.engine.core.volume.PalettedVolume;

import java.util.List;
import java.util.Objects;

/**
 * A complete blueprint in memory: metadata, the voxel volume, and any multiblock controllers that
 * were identified while capturing it.
 *
 * <p>The payload of a block entity is an opaque {@code byte[]}. Encoding it is the Minecraft
 * layer's job (NBT), which keeps this type free of game classes and lets the codec be unit tested.
 *
 * @param metadata describes the volume; its dimensions must equal the volume's
 * @param volume   the blocks, in the compact palette representation
 * @param cores    multiblock controllers, possibly empty
 */
public record Blueprint(BlueprintMetadata metadata,
                        PalettedVolume<BlockStateId, byte[]> volume,
                        List<MultiblockCore> cores) {

    public Blueprint {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(volume, "volume");
        cores = List.copyOf(Objects.requireNonNull(cores, "cores"));
        if (metadata.sizeX() != volume.sizeX()
                || metadata.sizeY() != volume.sizeY()
                || metadata.sizeZ() != volume.sizeZ()) {
            throw new IllegalArgumentException(
                    "metadata size " + metadata.sizeX() + "x" + metadata.sizeY() + "x" + metadata.sizeZ()
                            + " does not match volume " + volume.sizeX() + "x" + volume.sizeY() + "x" + volume.sizeZ());
        }
    }
}
