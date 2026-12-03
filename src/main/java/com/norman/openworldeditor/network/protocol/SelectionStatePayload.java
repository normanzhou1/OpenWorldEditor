package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Server → client: the authoritative selection of this player.
 *
 * <p>One packet carries both the confirmed box and the "first corner placed, waiting for the
 * second" state: a single corner is reported as a one-block box. That keeps the client renderer
 * trivial (always draw a box) while the server keeps the distinction in {@code CornerSelection}.
 *
 * @param present   whether anything is selected at all
 * @param minX      inclusive minimum along X
 * @param minY      inclusive minimum along Y
 * @param minZ      inclusive minimum along Z
 * @param maxX      inclusive maximum along X
 * @param maxY      inclusive maximum along Y
 * @param maxZ      inclusive maximum along Z
 * @param note      empty normally; a rejection reason when the server refused the selection
 */
public record SelectionStatePayload(
        boolean present,
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ,
        String note) implements CustomPacketPayload {

    /** Longest note the client accepts; a refusal reason is one short sentence. */
    public static final int MAX_NOTE_LENGTH = 160;

    public SelectionStatePayload {
        Objects.requireNonNull(note, "note");
        if (note.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("note is too long: " + note.length());
        }
        if (present && (minX > maxX || minY > maxY || minZ > maxZ)) {
            throw new IllegalArgumentException(
                    "min must not exceed max, got " + minX + ".." + maxX + ", "
                            + minY + ".." + maxY + ", " + minZ + ".." + maxZ);
        }
    }

    private static final SelectionStatePayload INACTIVE =
            new SelectionStatePayload(false, 0, 0, 0, 0, 0, 0, "");

    public static SelectionStatePayload inactive() {
        return INACTIVE;
    }

    /** A normal selection (or a single pending corner) in block coordinates. */
    public static SelectionStatePayload of(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        return new SelectionStatePayload(true, minX, minY, minZ, maxX, maxY, maxZ, "");
    }

    /** Nothing is selected, and here is why (selection refused by the limits). */
    public static SelectionStatePayload refused(String note) {
        Objects.requireNonNull(note, "note");
        return new SelectionStatePayload(false, 0, 0, 0, 0, 0, 0, note);
    }

    public int sizeX() {
        return present ? maxX - minX + 1 : 0;
    }

    public int sizeY() {
        return present ? maxY - minY + 1 : 0;
    }

    public int sizeZ() {
        return present ? maxZ - minZ + 1 : 0;
    }

    /** Block count as a {@code long}: a large selection must not overflow an {@code int}. */
    public long volume() {
        return present ? (long) sizeX() * sizeY() * sizeZ() : 0L;
    }

    public static final Type<SelectionStatePayload> TYPE = new Type<>(EditorProtocol.SELECTION_STATE);

    public static final StreamCodec<FriendlyByteBuf, SelectionStatePayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBoolean(payload.present());
                if (payload.present()) {
                    buffer.writeVarInt(payload.minX());
                    buffer.writeVarInt(payload.minY());
                    buffer.writeVarInt(payload.minZ());
                    buffer.writeVarInt(payload.maxX());
                    buffer.writeVarInt(payload.maxY());
                    buffer.writeVarInt(payload.maxZ());
                }
                buffer.writeUtf(payload.note(), MAX_NOTE_LENGTH);
            },
            buffer -> {
                boolean present = buffer.readBoolean();
                if (!present) {
                    return new SelectionStatePayload(false, 0, 0, 0, 0, 0, 0, buffer.readUtf(MAX_NOTE_LENGTH));
                }
                return new SelectionStatePayload(true,
                        buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readUtf(MAX_NOTE_LENGTH));
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
