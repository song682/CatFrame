package decok.dfcdvadstf.catframe.adapter.vanilla.model;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import decok.dfcdvadstf.catframe.model.state.BlockStateDefinition;
import decok.dfcdvadstf.catframe.world.level.block.state.PistonType;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Regression coverage for the piston head type migration.
 */
public class PistonStateMigrationTest {

    @Test
    public void pistonTypeSerializesHighVersionNames() {
        assertEquals("normal", PistonType.DEFAULT.toString());
        assertEquals("sticky", PistonType.STICKY.getSerializedName());
        assertEquals(Arrays.asList("normal", "sticky"), VanillaStateDefinitions.PISTON_TYPE.getNames());
    }

    @Test
    public void pistonHeadTypeMetadataMappingPreservesFacingBits() {
        assertEquals(PistonType.DEFAULT, VanillaStateDefinitions.PISTON_TYPE_B3.decode(0));
        assertEquals(PistonType.STICKY, VanillaStateDefinitions.PISTON_TYPE_B3.decode(8));
        assertEquals(11, VanillaStateDefinitions.PISTON_TYPE_B3.getMeta(PistonType.STICKY, 3));
        assertEquals(3, VanillaStateDefinitions.PISTON_TYPE_B3.getMeta(PistonType.DEFAULT, 11));
    }

    @Test
    public void pistonHeadVariantKeysMatchBlockstateJson() throws IOException {
        BlockStateDefinition<String> head = new BlockStateDefinition.Builder<String>("piston_head")
                .add(VanillaStateDefinitions.PISTON_FACING_META, VanillaStateDefinitions.PISTON_TYPE_B3)
                .create();
        Set<String> keys = variantKeys();
        for (int meta = 0; meta < 16; meta++) {
            assertTrue(keys.contains(head.getStateFromMeta(meta).toVariantKey()));
        }
    }

    @Test
    public void pistonHeadJsonUsesTypeVocabularyAndExistingModels() throws IOException {
        Set<String> keys = variantKeys();
        assertEquals(12, keys.size());
        for (String key : keys) {
            assertFalse(key.contains("sticky="));
            assertTrue(key.contains("type=normal") || key.contains("type=sticky"));
        }
    }

    private static Set<String> variantKeys() throws IOException {
        String resource = "/assets/minecraft/blockstates/piston_head.json";
        try (InputStream in = PistonStateMigrationTest.class.getResourceAsStream(resource)) {
            assertNotNull(resource, in);
            Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
            JsonObject root = new JsonParser().parse(reader).getAsJsonObject();
            JsonObject variants = root.getAsJsonObject("variants");
            Set<String> keys = new HashSet<String>();
            for (Map.Entry<String, JsonElement> entry : variants.entrySet()) {
                keys.add(entry.getKey());
                String modelId = entry.getValue().getAsJsonObject().get("model").getAsString();
                String[] id = modelId.split(":", 2);
                String modelResource = "/assets/" + id[0] + "/models/" + id[1] + ".json";
                assertNotNull(modelId, PistonStateMigrationTest.class.getResource(modelResource));
            }
            return keys;
        }
    }
}
