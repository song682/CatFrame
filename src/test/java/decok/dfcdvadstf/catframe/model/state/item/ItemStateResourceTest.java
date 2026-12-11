package decok.dfcdvadstf.catframe.model.state.item;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

import java.io.InputStream;
import java.io.InputStreamReader;

import static org.junit.Assert.assertNotNull;

/**
 * Guards the shipped items/ definitions that previously failed to parse or pointed their
 * fallback at a model path that does not exist.
 */
public class ItemStateResourceTest {

    @Test
    public void shippedItemDefinitionsParse() {
        String[] names = {
                "activator_rail", "minecart", "mushroom_stew", "record_far", "record_11",
                "planks", "leaves", "leaves2", "log2", "dye"
        };
        for (String name : names) {
            JsonObject json = readJson("/assets/minecraft/items/" + name + ".json");
            assertNotNull(name + " must parse", ItemStateNode.parseRootFull(json));
        }
    }

    @Test
    public void correctedFallbackModelsExist() {
        String[] models = {
                "block/oak_planks", "block/oak_leaves", "block/acacia_leaves",
                "block/acacia_log", "item/dye_white"
        };
        for (String model : models) {
            assertNotNull("missing model " + model,
                    ItemStateResourceTest.class.getResource(
                            "/assets/minecraft/models/" + model + ".json"));
        }
    }

    private static JsonObject readJson(String path) {
        InputStream stream = ItemStateResourceTest.class.getResourceAsStream(path);
        assertNotNull("missing resource " + path, stream);
        return new JsonParser().parse(new InputStreamReader(stream)).getAsJsonObject();
    }
}
