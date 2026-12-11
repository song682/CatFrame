package decok.dfcdvadstf.catframe.mixin;

import com.gtnewhorizon.gtnhmixins.builders.IMixins;
import com.gtnewhorizon.gtnhmixins.builders.MixinBuilder;

/**
 * Declarative registry of every mixin shipped by the mod. All of them are
 * served by a single ordinary channel: {@link CatFrameMixinPlugin} selects them
 * from {@code Mixin} when the {@code mixins.catframe.json} config loads.
 * Every builder must therefore leave the phase unset ({@code null}), as
 * required by the
 * {@link org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin}
 * channel.
 */
public enum Mixins implements IMixins {

        /** Repository and GUI integration of the built-in resource packs. */
        BUILTIN_RESOURCE_PACKS(Side.CLIENT,
                "middle.resource.MixinBuiltinResourcePackRepository",
                "middle.resource.MixinBuiltinResourcePackRepositoryEntry",
                "middle.resource.MixinBuiltinResourcePackListEntryFound"),

        /** Registration of the CatFrame {@code stretching} mcmeta section in the vanilla pipeline. */
        TEXTURE_METADATA(Side.CLIENT, "middle.resource.MixinMinecraftMetadataSection"),

        /** Keyboard dispatch and the public keyboard event bridge for screens. */
        SCREEN_INPUT(Side.CLIENT,
                "middle.event.MixinGuiScreen",
                "middle.event.MixinGuiScreenEventBridge"
        ),

        /** Render pipeline interception: block rendering and chunk compile hooks. */
        RENDERING(Side.CLIENT,
                "middle.render.MixinRenderBlocks",
                "middle.render.MixinTextureMapAccessor",
                "middle.render.MixinWorldRenderer",
                "middle.render.MixinBlock",
                "middle.render.MixinEntityDiggingFX",
                "middle.render.MixinGuiScreenPipFlush"
        ),

        /** Built-in pack startup bootstrap on the first vanilla refresh after preInit. */
        BUILTIN_PACK_BOOTSTRAP(Side.CLIENT, "middle.resource.MixinMinecraftRefreshResources");

        private final MixinBuilder builder;

        Mixins(Side side, String... mixins) {
            this.builder = new MixinBuilder().addSidedMixins(side, mixins);
        }

        @Override
        public MixinBuilder getBuilder() {
            return this.builder;
        }

}
