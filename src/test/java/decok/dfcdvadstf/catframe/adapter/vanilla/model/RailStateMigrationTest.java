package decok.dfcdvadstf.catframe.adapter.vanilla.model;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.world.level.block.state.RailShape;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Regression coverage for vanilla rail metadata decoding and blockstate resources.
 */
public class RailStateMigrationTest {

    private static final RailShape[] POWERED_SHAPES = {
            RailShape.NORTH_SOUTH,
            RailShape.EAST_WEST,
            RailShape.ASCENDING_EAST,
            RailShape.ASCENDING_WEST,
            RailShape.ASCENDING_NORTH,
            RailShape.ASCENDING_SOUTH
    };

    @Test
    public void railShapeSerializesAndDetectsSlopes() {
        assertEquals("north_south", RailShape.NORTH_SOUTH.toString());
        assertEquals("north_east", RailShape.NORTH_EAST.getSerializedName());
        assertTrue(RailShape.ASCENDING_EAST.isSlope());
        assertTrue(RailShape.ASCENDING_WEST.isSlope());
        assertTrue(RailShape.ASCENDING_NORTH.isSlope());
        assertTrue(RailShape.ASCENDING_SOUTH.isSlope());
        assertFalse(RailShape.NORTH_EAST.isSlope());
        assertFalse(RailShape.SOUTH_WEST.isSlope());
    }

    @Test
    public void normalRailMetadataMatchesVanillaLayout() {
        RailShape[] expected = {
                RailShape.NORTH_SOUTH,
                RailShape.EAST_WEST,
                RailShape.ASCENDING_EAST,
                RailShape.ASCENDING_WEST,
                RailShape.ASCENDING_NORTH,
                RailShape.ASCENDING_SOUTH,
                RailShape.SOUTH_EAST,
                RailShape.SOUTH_WEST,
                RailShape.NORTH_WEST,
                RailShape.NORTH_EAST
        };
        for (int meta = 0; meta < expected.length; meta++) {
            assertEquals(expected[meta], VanillaStateDefinitions.RAIL_SHAPE_META.decode(meta));
        }
        assertEquals(RailShape.NORTH_SOUTH, VanillaStateDefinitions.RAIL_SHAPE_META.decode(15));
    }

    @Test
    public void poweredRailMetadataMasksShapeAndReadsPowerBit() {
        for (int meta = 0; meta < 16; meta++) {
            int rawShape = meta & 7;
            RailShape expectedShape = rawShape < POWERED_SHAPES.length
                    ? POWERED_SHAPES[rawShape]
                    : RailShape.NORTH_SOUTH;
            assertEquals(expectedShape, VanillaStateDefinitions.POWERED_RAIL_SHAPE_META.decode(meta));
            assertEquals((meta & 8) != 0, VanillaStateDefinitions.RAIL_POWERED_B3.decode(meta));
        }
        assertEquals(11, VanillaStateDefinitions.RAIL_POWERED_B3.getMeta(Boolean.TRUE, 3));
        assertEquals(3, VanillaStateDefinitions.RAIL_POWERED_B3.getMeta(Boolean.FALSE, 11));
    }

    @Test
    public void residentStateVariantKeysMatchBlockstateJson() throws IOException {
        BlockStateDefinition<String> normal = new BlockStateDefinition.Builder<String>("rail")
                .add(VanillaStateDefinitions.RAIL_SHAPE_META)
                .create();
        Set<String> normalKeys = variantKeys("rail.json");
        for (int meta = 0; meta < 16; meta++) {
            assertTrue(normalKeys.contains(normal.getStateFromMeta(meta).toVariantKey()));
        }

        BlockStateDefinition<String> powered = new BlockStateDefinition.Builder<String>("powered_rail")
                .add(VanillaStateDefinitions.RAIL_POWERED_B3, VanillaStateDefinitions.POWERED_RAIL_SHAPE_META)
                .create();
        Set<String> poweredKeys = variantKeys("powered_rail.json");
        for (int meta = 0; meta < 16; meta++) {
            String key = powered.getStateFromMeta(meta).toVariantKey();
            assertTrue(poweredKeys.contains(key));
            assertTrue(variantKeys("detector_rail.json").contains(key));
            assertTrue(variantKeys("activator_rail.json").contains(key));
        }
    }

    @Test
    public void poweredBitSelectsOnModelsForAllPoweredRails() throws IOException {
        for (String fileName : new String[] { "powered_rail.json", "detector_rail.json", "activator_rail.json" }) {
            JsonObject variants = variants(fileName);
            for (Map.Entry<String, JsonElement> entry : variants.entrySet()) {
                boolean powered = entry.getKey().contains("powered=true");
                String modelId = entry.getValue().getAsJsonObject().get("model").getAsString();
                assertEquals(fileName + ": " + entry.getKey(), powered, modelId.contains("_on"));
            }
        }
    }

    @Test
    public void railBlockstateVariantsMatchDeclaredDomainsAndModels() throws IOException {
        Set<String> normalExpected = new HashSet<String>();
        for (RailShape shape : RailShape.values()) {
            normalExpected.add("shape=" + shape.getSerializedName());
        }
        assertEquals(normalExpected, variantKeys("rail.json"));

        Set<String> poweredExpected = new HashSet<String>();
        for (boolean powered : new boolean[] { false, true }) {
            for (RailShape shape : POWERED_SHAPES) {
                poweredExpected.add("powered=" + powered + ",shape=" + shape.getSerializedName());
            }
        }
        assertEquals(poweredExpected, variantKeys("powered_rail.json"));
        assertEquals(poweredExpected, variantKeys("detector_rail.json"));
        assertEquals(poweredExpected, variantKeys("activator_rail.json"));
    }

    private static Set<String> variantKeys(String fileName) throws IOException {
        Set<String> keys = new HashSet<String>();
        for (Map.Entry<String, JsonElement> entry : variants(fileName).entrySet()) {
            keys.add(entry.getKey());
        }
        return keys;
    }

    private static JsonObject variants(String fileName) throws IOException {
        String resource = "/assets/minecraft/blockstates/" + fileName;
        try (InputStream in = RailStateMigrationTest.class.getResourceAsStream(resource)) {
            assertNotNull(fileName, in);
            Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
            JsonObject root = new JsonParser().parse(reader).getAsJsonObject();
            JsonObject variants = root.getAsJsonObject("variants");
            for (Map.Entry<String, JsonElement> entry : variants.entrySet()) {
                String modelId = entry.getValue().getAsJsonObject().get("model").getAsString();
                String[] id = modelId.split(":", 2);
                String modelResource = "/assets/" + id[0] + "/models/" + id[1] + ".json";
                assertNotNull(modelId, RailStateMigrationTest.class.getResource(modelResource));
            }
            return variants;
        }
    }
}
