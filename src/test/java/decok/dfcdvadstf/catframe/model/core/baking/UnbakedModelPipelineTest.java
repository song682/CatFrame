package decok.dfcdvadstf.catframe.model.core.baking;

import decok.dfcdvadstf.catframe.model.core.ModelJson;
import decok.dfcdvadstf.catframe.model.core.TextureSlots;
import decok.dfcdvadstf.catframe.model.core.baking.JsonModelBake.BakedQuad;
import decok.dfcdvadstf.catframe.model.state.block.BlockStateModelPart;
import net.minecraft.util.IIcon;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class UnbakedModelPipelineTest {

    @Test
    public void unbakedModelDefaultsMatchHighVersionContract() {
        UnbakedModel model = new UnbakedModel() {};

        assertNull(model.ambientOcclusion());
        assertNull(model.guiLight());
        assertNull(model.transforms());
        assertSame(TextureSlots.Data.EMPTY, model.textureSlots());
        assertNull(model.geometry());
        assertNull(model.parent());
        assertNull(model.forceTranslucentTextureVars());
    }

    @Test
    public void guiLightParsesNamesAndReportsBlockLighting() {
        assertSame(UnbakedModel.GuiLight.FRONT, UnbakedModel.GuiLight.getByName("front"));
        assertSame(UnbakedModel.GuiLight.SIDE, UnbakedModel.GuiLight.getByName("side"));
        assertFalse(UnbakedModel.GuiLight.FRONT.lightLikeBlock());
        assertTrue(UnbakedModel.GuiLight.SIDE.lightLikeBlock());
    }

    @Test
    public void modelJsonAdapterExposesMetadataAndSeparateGeometry() {
        ModelJson json = new ModelJson();
        json.parent = "block/cube_all";
        json.guiLight = "front";
        json.ambientocclusion = false;
        json.textures = new HashMap<>();
        json.textures.put("particle", "block/stone");
        json.textureForceTranslucent = new HashMap<>();
        json.textureForceTranslucent.put("layer0", true);
        json.display = new HashMap<>();

        UnbakedModel model = new ModelJsonUnbakedAdapter(json);

        assertEquals("block/cube_all", model.parent());
        assertSame(UnbakedModel.GuiLight.FRONT, model.guiLight());
        assertEquals(Boolean.FALSE, model.ambientOcclusion());
        assertSame(json.display, model.transforms());
        assertEquals("block/stone", model.textureSlots().textures().get("particle"));
        assertTrue(model.forceTranslucentTextureVars().contains("layer0"));
        assertNotNull(model.geometry());
    }

    @Test
    public void textureSlotDataIsAnImmutableSnapshot() {
        Map<String, String> source = new HashMap<>();
        source.put("particle", "block/stone");
        TextureSlots.Data data = new TextureSlots.Data(source);
        source.put("particle", "block/dirt");

        assertEquals("block/stone", data.textures().get("particle"));
        try {
            data.textures().put("particle", "block/dirt");
            fail("texture slot data must be immutable");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
    }

    @Test
    public void bakerAppliesModelMetadataAfterGeometryBake() {
        BakedQuad quad = new BakedQuad();
        Map<String, ModelJson.DisplayTransform> transforms = new HashMap<>();
        UnbakedModel model = new UnbakedModel() {
            @Override
            public UnbakedModel.GuiLight guiLight() {
                return UnbakedModel.GuiLight.FRONT;
            }

            @Override
            public Boolean ambientOcclusion() {
                return false;
            }

            @Override
            public Map<String, ModelJson.DisplayTransform> transforms() {
                return transforms;
            }

            @Override
            public UnbakedGeometry geometry() {
                return (textures, context, state, name) -> Collections.singletonList(quad);
            }
        };

        BlockStateModelPart part = ModelBaker.bake(model, TextureSlots.empty(), ModelState.IDENTITY, "test");

        assertNotNull(part);
        assertEquals("front", quad.guiLight);
        assertEquals(Boolean.FALSE, quad.ambientOcclusion);
        assertSame(transforms, part.getDisplay());
        assertSame(quad, part.getAllQuads().get(0));
    }

    @Test
    public void resolvedJsonStillBakesCuboidGeometryAndParticleSlot() {
        ModelJson json = new ModelJson();
        json.guiLight = "front";
        json.ambientocclusion = false;
        json.textures = new HashMap<>();
        json.textures.put("all", "test/icon");
        json.textures.put(UnbakedModel.PARTICLE_TEXTURE_REFERENCE, "test/icon");

        ModelJson.Element element = new ModelJson.Element();
        element.from = new float[]{0, 0, 0};
        element.to = new float[]{16, 16, 16};
        element.faces = new ModelJson.Faces();
        element.faces.north = face("#all");
        element.faces.south = face("#all");
        element.faces.east = face("#all");
        element.faces.west = face("#all");
        element.faces.up = face("#all");
        element.faces.down = face("#all");
        json.elements = Collections.singletonList(element);

        IIcon icon = new TestIcon();
        Map<String, IIcon> iconMap = new HashMap<>();
        iconMap.put("test/icon", icon);

        BlockStateModelPart part = ModelBaker.bake(json, 0, 0, 0, "test:model", iconMap, false);

        assertNotNull(part);
        assertEquals(6, part.getAllQuads().size());
        assertSame(icon, part.particleSlotIcon());
        assertEquals("front", part.getAllQuads().get(0).guiLight);
        assertEquals(Boolean.FALSE, part.getAllQuads().get(0).ambientOcclusion);
    }

    private static ModelJson.Face face(String texture) {
        ModelJson.Face face = new ModelJson.Face();
        face.texture = texture;
        return face;
    }

    private static final class TestIcon implements IIcon {
        @Override
        public int getIconWidth() {
            return 16;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }

        @Override
        public float getMinU() {
            return 0;
        }

        @Override
        public float getMaxU() {
            return 1;
        }

        @Override
        public float getInterpolatedU(double value) {
            return (float) (value / 16.0);
        }

        @Override
        public float getMinV() {
            return 0;
        }

        @Override
        public float getMaxV() {
            return 1;
        }

        @Override
        public float getInterpolatedV(double value) {
            return (float) (value / 16.0);
        }

        @Override
        public String getIconName() {
            return "test/icon";
        }
    }

    @Test
    public void elementAmbientOcclusionOverridesModelDefault() {
        BakedQuad quad = new BakedQuad();
        quad.ambientOcclusion = true;
        UnbakedModel model = new UnbakedModel() {
            @Override
            public Boolean ambientOcclusion() {
                return false;
            }

            @Override
            public UnbakedGeometry geometry() {
                return (textures, context, state, name) -> Collections.singletonList(quad);
            }
        };

        ModelBaker.bake(model, TextureSlots.empty(), ModelState.IDENTITY);

        assertEquals(Boolean.TRUE, quad.ambientOcclusion);
    }
}
