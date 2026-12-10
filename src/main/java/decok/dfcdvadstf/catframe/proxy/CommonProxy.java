package decok.dfcdvadstf.catframe.proxy;

import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import decok.dfcdvadstf.catframe.BingoPlushyItem;
import decok.dfcdvadstf.catframe.BlueyPlushyItem;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.Tags;
import decok.dfcdvadstf.catframe.adapter.forge.event.ODorTag;
import decok.dfcdvadstf.catframe.adapter.forge.language.LanguageRegister;
import decok.dfcdvadstf.catframe.adapter.vanilla.model.RenderItemInFrameHandler;
import decok.dfcdvadstf.catframe.adapter.vanilla.model.TexturesStitch;
import decok.dfcdvadstf.catframe.core.RegisteredComponents;
import decok.dfcdvadstf.catframe.datapack.DataPackSync;
import decok.dfcdvadstf.catframe.model.state.block.BlockPlacementResolvers;
import decok.dfcdvadstf.catframe.network.OverlayNetwork;
import decok.dfcdvadstf.catframe.tags.TagManager;
import net.minecraftforge.common.MinecraftForge;
import org.spongepowered.asm.launch.MixinBootstrap;

public class CommonProxy {
    protected BlueyPlushyItem blueyPlushy;
    protected BingoPlushyItem bingoPlushy;

    public void preInit(FMLPreInitializationEvent event) {
        MixinBootstrap.init();

        OverlayNetwork.init();

        // Datapack sync (worklist C5): login trigger + post-apply broadcast.
        DataPackSync.register();

        // Datapack functions (D5): #minecraft:tick hook on the server tick.
        decok.dfcdvadstf.catframe.datapack.mcfunction.FunctionManager.register();

        // Common-side vanilla placement definitions must exist on both logical sides before
        // any ItemBlock can be placed (dedicated servers included).
        BlockPlacementResolvers.registerVanilla();

        // Scan CatFrame's own jar/directory for JSON lang files and inject them
        LanguageRegister.load();
        // Register data components
        RegisteredComponents.registerAll();
        MinecraftForge.EVENT_BUS.register(new TexturesStitch());
        MinecraftForge.EVENT_BUS.register(new ODorTag());
        MinecraftForge.EVENT_BUS.register(new RenderItemInFrameHandler());

        if (CatFrame.config.enableBlueyPlushy) {
            blueyPlushy = new BlueyPlushyItem();
            bingoPlushy = new BingoPlushyItem();
            GameRegistry.registerItem(blueyPlushy, "bluey_plushy");
            GameRegistry.registerItem(bingoPlushy, "bingo_plushy");
            TagManager.add(Tags.MODID, "plushy", blueyPlushy);
            TagManager.add(Tags.MODID, "plushy", bingoPlushy);
        }
    }

    public void init(FMLInitializationEvent event) {
        ODorTag.onInit();
    }
    public void postInit(FMLPostInitializationEvent event) {}
}
