package com.norman.openworldeditor.engine.core.world;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerrainPlanarizerTest {

    private static final String AIR = "minecraft:air";
    private static final String WATER = "minecraft:water";
    private static final String DIRT = "minecraft:dirt";
    private static final String NATURAL_STONE = "minecraft:stone";
    private static final String FOUNDATION = "minecraft:stone_bricks";
    private static final String CHEST = "minecraft:chest";
    private static final String BEDROCK = "minecraft:bedrock";

    private static final TerrainPlanarizer.BlockClassifier<String> CLASSIFIER = (state, hasBe) -> {
        if (BEDROCK.equals(state)) {
            return BlockTerrainClass.UNBREAKABLE;
        }
        if (AIR.equals(state) || WATER.equals(state)) {
            return BlockTerrainClass.AIR_OR_REPLACEABLE;
        }
        if (hasBe || CHEST.equals(state) || FOUNDATION.equals(state)) {
            return BlockTerrainClass.PROTECTED_STRUCTURE;
        }
        return BlockTerrainClass.NATURAL_TERRAIN;
    };

    @Test
    void solidPlanarizeClearsAboveFillsBelowAndStopsAtSolidGround() {
        BlockBox box = new BlockBox(0, 60, 0, 1, 65, 1);
        PalettedVolume<String, String> before = PalettedVolume.empty(2, 6, 2, AIR);
        // Column (0,0): hill above datum=62 and solid ground below a 1-block void at y=61.
        before.set(0, 0, 0, NATURAL_STONE); // y=60 solid ground
        before.set(0, 1, 0, WATER);         // y=61 hollow filled with water
        before.set(0, 2, 0, DIRT);          // y=62 datum -> replaced with foundation
        before.set(0, 3, 0, DIRT);          // y=63 cleared
        before.set(0, 4, 0, DIRT);          // y=64 cleared
        // Column (1,0): deep air cave at y=60,61 above bedrock or solid, and datum empty.
        before.set(1, 0, 0, WATER);         // y=60 water below solid layer? Let's test stopAtSolidGround
        before.set(1, 1, 0, NATURAL_STONE); // y=61 solid stops downward fill before y=60

        PlanarizeOptions opts = PlanarizeOptions.defaults(62);
        TerrainPlanarizer.Plan<String, String> plan =
                TerrainPlanarizer.compute(box, before, AIR, FOUNDATION, opts, CLASSIFIER);

        PalettedVolume<String, String> out = plan.targetVolume();
        // Column (0,0)
        assertEquals(NATURAL_STONE, out.get(0, 0, 0));
        assertEquals(FOUNDATION, out.get(0, 1, 0));
        assertEquals(FOUNDATION, out.get(0, 2, 0));
        assertEquals(AIR, out.get(0, 3, 0));
        assertEquals(AIR, out.get(0, 4, 0));

        // Column (1,0): stopped at y=61 stone, so y=60 water stays untouched
        assertEquals(WATER, out.get(1, 0, 0));
        assertEquals(NATURAL_STONE, out.get(1, 1, 0));
        assertEquals(FOUNDATION, out.get(1, 2, 0));
        assertEquals(FOUNDATION, out.get(0, 0, 1));
        assertEquals(FOUNDATION, out.get(1, 0, 1));
        assertEquals(2, plan.clearedBlocks());
        assertEquals(9, plan.filledBlocks()); // 4 deck cells + (0,61,0) + 2x2 void cells at z=1
        assertEquals(0, plan.skippedProtectedBlocks());
    }

    @Test
    void deckAndPillarsAlignsToWorldGridIncludingNegativeCoordinates() {
        BlockBox box = new BlockBox(-4, 60, -4, 4, 65, 4);
        PalettedVolume<String, String> before = PalettedVolume.empty(
                box.sizeX(), box.sizeY(), box.sizeZ(), AIR);

        PlanarizeOptions opts = new PlanarizeOptions(
                64, FoundationFillMode.DECK_AND_PILLARS, 4, true, true, true, true);
        TerrainPlanarizer.Plan<String, String> plan =
                TerrainPlanarizer.compute(box, before, AIR, FOUNDATION, opts, CLASSIFIER);

        PalettedVolume<String, String> out = plan.targetVolume();
        for (int lz = 0; lz < box.sizeZ(); lz++) {
            int wz = box.minZ() + lz;
            for (int lx = 0; lx < box.sizeX(); lx++) {
                int wx = box.minX() + lx;
                // Full deck at y=64 (ly=4)
                assertEquals(FOUNDATION, out.get(lx, 4, lz));
                // Pillars at multiples of 4: -4, 0, 4
                boolean isPillar = (Math.floorMod(wx, 4) == 0) && (Math.floorMod(wz, 4) == 0);
                for (int ly = 0; ly < 4; ly++) {
                    assertEquals(isPillar ? FOUNDATION : AIR, out.get(lx, ly, lz));
                }
            }
        }
        // 9x9 deck (81) + 9 pillars * 4 height (36) = 117 filled
        assertEquals(117, plan.filledBlocks());
    }

    @Test
    void protectedStructuresAndBlockEntitiesRemainIntactWhenProtectionEnabled() {
        BlockBox box = new BlockBox(10, 62, 10, 11, 66, 10);
        PalettedVolume<String, String> before = PalettedVolume.empty(2, 5, 1, AIR);
        // x=10: chest at datum y=63 with BE payload, natural stone above at y=64
        before.set(0, 1, 0, CHEST);
        before.putBlockEntity(0, 1, 0, "{Items:[diamond:64]}");
        before.set(0, 2, 0, NATURAL_STONE);
        // x=11: protected building block above datum y=65 with BE
        before.set(1, 3, 0, CHEST);
        before.putBlockEntity(1, 3, 0, "{Items:[iron:16]}");

        PlanarizeOptions opts = PlanarizeOptions.defaults(63);
        TerrainPlanarizer.Plan<String, String> plan =
                TerrainPlanarizer.compute(box, before, AIR, FOUNDATION, opts, CLASSIFIER);

        PalettedVolume<String, String> out = plan.targetVolume();
        assertEquals(CHEST, out.get(0, 1, 0));
        assertEquals("{Items:[diamond:64]}", out.blockEntity(0, 1, 0));
        assertEquals(AIR, out.get(0, 2, 0));
        assertEquals(CHEST, out.get(1, 3, 0));
        assertEquals("{Items:[iron:16]}", out.blockEntity(1, 3, 0));
        assertEquals(1, plan.clearedBlocks());
        assertEquals(2, plan.skippedProtectedBlocks());
    }

    @Test
    void disablingProtectionReplacesStructuresButNeverOverwritesUnbreakable() {
        BlockBox box = new BlockBox(0, 62, 0, 1, 65, 0);
        PalettedVolume<String, String> before = PalettedVolume.empty(2, 4, 1, AIR);
        before.set(0, 2, 0, CHEST);
        before.putBlockEntity(0, 2, 0, "{Items:[gold:8]}");
        before.set(0, 1, 0, BEDROCK); // at datum y=63
        before.set(1, 2, 0, BEDROCK); // above datum y=64

        PlanarizeOptions opts = new PlanarizeOptions(
                63, FoundationFillMode.SOLID, 8, true, true, false, true);
        TerrainPlanarizer.Plan<String, String> plan =
                TerrainPlanarizer.compute(box, before, AIR, FOUNDATION, opts, CLASSIFIER);

        PalettedVolume<String, String> out = plan.targetVolume();
        assertEquals(AIR, out.get(0, 2, 0));
        assertFalse(out.hasBlockEntity(0, 2, 0));
        assertEquals(BEDROCK, out.get(0, 1, 0));
        assertEquals(BEDROCK, out.get(1, 2, 0));
    }

    @Test
    void togglesDisableClearAboveOrFillBelowIndependently() {
        BlockBox box = new BlockBox(0, 62, 0, 0, 65, 0);
        PalettedVolume<String, String> before = PalettedVolume.empty(1, 4, 1, AIR);
        before.set(0, 3, 0, DIRT); // above datum=63

        PlanarizeOptions fillOnly = new PlanarizeOptions(
                63, FoundationFillMode.SOLID, 8, false, true, true, true);
        TerrainPlanarizer.Plan<String, String> p1 =
                TerrainPlanarizer.compute(box, before, AIR, FOUNDATION, fillOnly, CLASSIFIER);
        assertEquals(DIRT, p1.targetVolume().get(0, 3, 0));
        assertEquals(FOUNDATION, p1.targetVolume().get(0, 1, 0));
        assertEquals(FOUNDATION, p1.targetVolume().get(0, 0, 0));

        PlanarizeOptions clearOnly = new PlanarizeOptions(
                63, FoundationFillMode.SOLID, 8, true, false, true, true);
        TerrainPlanarizer.Plan<String, String> p2 =
                TerrainPlanarizer.compute(box, before, AIR, FOUNDATION, clearOnly, CLASSIFIER);
        assertEquals(AIR, p2.targetVolume().get(0, 3, 0));
        assertEquals(AIR, p2.targetVolume().get(0, 1, 0));
    }

    @Test
    void handlesDatumOutsideRegionVerticalBounds() {
        BlockBox aboveDatumBox = new BlockBox(0, 70, 0, 0, 72, 0);
        PalettedVolume<String, String> before = PalettedVolume.empty(1, 3, 1, DIRT);
        TerrainPlanarizer.Plan<String, String> plan = TerrainPlanarizer.compute(
                aboveDatumBox, before, AIR, FOUNDATION, PlanarizeOptions.defaults(64), CLASSIFIER);
        assertEquals(3, plan.clearedBlocks());
        assertEquals(0, plan.filledBlocks());
        assertEquals(AIR, plan.targetVolume().get(0, 0, 0));
        assertEquals(AIR, plan.targetVolume().get(0, 2, 0));
    }

    @Test
    void doesNotAliasBeforeVolumeWhenReplacingBlockEntityCell() {
        BlockBox box = new BlockBox(0, 63, 0, 0, 64, 0);
        PalettedVolume<String, String> before = PalettedVolume.empty(1, 2, 1, AIR);
        before.set(0, 0, 0, CHEST);
        before.putBlockEntity(0, 0, 0, "{tag:1}");

        PlanarizeOptions opts = new PlanarizeOptions(
                63, FoundationFillMode.SOLID, 8, true, true, false, true);
        TerrainPlanarizer.Plan<String, String> plan =
                TerrainPlanarizer.compute(box, before, AIR, FOUNDATION, opts, CLASSIFIER);

        assertEquals(FOUNDATION, plan.targetVolume().get(0, 0, 0));
        assertFalse(plan.targetVolume().hasBlockEntity(0, 0, 0));
        assertEquals(CHEST, before.get(0, 0, 0));
        assertTrue(before.hasBlockEntity(0, 0, 0));
    }

    @Test
    void rejectsInvalidSpacingOrMismatchedVolumeDimensions() {
        assertThrows(IllegalArgumentException.class, () ->
                new PlanarizeOptions(64, FoundationFillMode.SOLID, 1, true, true, true, true));
        assertThrows(IllegalArgumentException.class, () ->
                new PlanarizeOptions(64, FoundationFillMode.SOLID, 65, true, true, true, true));

        BlockBox box = new BlockBox(0, 64, 0, 2, 65, 2);
        PalettedVolume<String, String> wrong = PalettedVolume.empty(2, 2, 3, AIR);
        assertThrows(IllegalArgumentException.class, () ->
                TerrainPlanarizer.compute(box, wrong, AIR, FOUNDATION, PlanarizeOptions.defaults(64), CLASSIFIER));
    }
}
