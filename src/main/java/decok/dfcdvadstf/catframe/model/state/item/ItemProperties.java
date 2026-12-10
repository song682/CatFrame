package decok.dfcdvadstf.catframe.model.state.item;

import decok.dfcdvadstf.catframe.model.render.api.RenderPhase;
import decok.dfcdvadstf.catframe.world.level.block.state.property.LazyPropertyMap;
import decok.dfcdvadstf.catframe.world.level.block.state.property.Property;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import java.util.Map;

/**
 * Predefined item property constants + runtime property set construction utilities.
 * <p>
 * Reuses the block-side {@link Property} system to define type-safe constants for item properties.
 * Every frame at runtime, a {@code Map<String, Comparable<?>>} property set is built from the
 * ItemStack + RenderPhase, for evaluation by the {@link ItemStateNode} decision tree.
 *
 * <h3>Block Property vs Item Property</h3>
 * <ul>
 *   <li>Block Property: world position → fixed property value → blockstate JSON variants/multipart</li>
 *   <li>Item Property: ItemStack → computed live every frame → items/ JSON decision tree</li>
 * </ul>

 */
public class ItemProperties {

    public static boolean defaultsRegistered = false;

    // ---- Boolean properties ----
    public static final String USING_ITEM = "using_item";
    public static final String BROKEN = "broken";
    public static final String DAMAGED = "damaged";
    public static final String SELECTED = "selected";
    public static final String CARRIED = "carried";
    public static final String CUSTOM_MODEL_DATA_BOOL = "custom_model_data_bool";
    public static final String COMPONENT = "component";
    public static final String HAS_COMPONENT = "has_component";
    public static final String EXTENDED_VIEW = "extended_view";
    public static final String FISHING_ROD_CAST = "fishing_rod/cast";
    public static final String KEYBIND_DOWN = "keybind_down";
    public static final String VIEW_ENTITY = "view_entity";
    public static final String CATFRAME_POTION_SPLASH = "catframe:potion_splash";

    // ---- Numeric properties ----
    public static final String DAMAGE = "damage";
    public static final String CATFRAME_META = "catframe:meta";
    public static final String COUNT = "count";
    public static final String USE_DURATION = "use_duration";
    public static final String USE_CYCLE = "use_cycle";
    public static final String COOLDOWN = "cooldown";
    public static final String TIME = "time";
    public static final String COMPASS = "compass";
    public static final String CROSSBOW_PULL = "crossbow/pull";
    public static final String CUSTOM_MODEL_DATA_FLOAT = "custom_model_data_float";

    // ---- Enum / string-valued properties ----
    public static final String DISPLAY_CONTEXT = "display_context";
    public static final String CUSTOM_MODEL_DATA_STRING = "custom_model_data_string";
    public static final String MAIN_HAND = "main_hand";
    public static final String CONTEXT_DIMENSION = "context_dimension";
    public static final String CONTEXT_ENTITY_TYPE = "context_entity_type";
    public static final String BLOCK_STATE = "block_state";
    public static final String CHARGE_TYPE = "charge_type";
    public static final String TRIM_MATERIAL = "trim_material";
    public static final String LOCAL_TIME = "local_time";
    public static final String MAX_DAMAGE = "max_damage";

    // ==================== Runtime property set construction ====================

    /**
     * Builds the runtime property set from an ItemStack + RenderPhase.
     * <p>
     * Returns a lazy Map ({@link LazyPropertyMap}) that only calls the provider to compute a value
     * when the decision tree actually accesses the property. Most decision trees access only 1-3
     * properties per frame, avoiding unnecessary NBT reads and player state queries.
     *
     * @param stack the ItemStack currently being rendered
     * @param phase the current render phase
     * @return the lazy property set (property name → value)
     */
    public static Map<String, Comparable<?>> buildProperties(ItemStack stack, RenderPhase phase) {
        // Ensure the default properties are registered
        registerDefaults();
        return new LazyPropertyMap(ItemPropertyRegistry.getAll(), stack, phase);
    }

    static synchronized void registerDefaults() {
        if (defaultsRegistered) return;
        defaultsRegistered = true;

        // ==================== Boolean properties (13) ====================

        ItemPropertyRegistry.register(USING_ITEM, (stack, phase) -> {
            if (stack == null) return Boolean.FALSE;
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            if (player != null && player.isUsingItem()) {
                ItemStack using = player.getItemInUse();
                return using != null && using == stack;
            }
            return Boolean.FALSE;
        });

        ItemPropertyRegistry.register(BROKEN, (stack, phase) -> {
            if (stack == null) return Boolean.FALSE;
            int dmg = stack.getItemDamage();
            int max = stack.getMaxDamage();
            return max > 0 && dmg >= max;
        });

        ItemPropertyRegistry.register(DAMAGED, (stack, phase) ->
                stack != null && stack.getItemDamage() > 0 ? Boolean.TRUE : Boolean.FALSE);

        ItemPropertyRegistry.register(SELECTED, (stack, phase) -> {
            if (stack == null) return Boolean.FALSE;
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            if (player == null) return Boolean.FALSE;
            ItemStack held = player.inventory.getCurrentItem();
            return held != null && held == stack;
        });

        ItemPropertyRegistry.register(CARRIED, (stack, phase) -> {
            if (stack == null) return Boolean.FALSE;
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            if (player == null) return Boolean.FALSE;
            ItemStack carried = player.inventory.getItemStack();
            return carried != null && carried == stack;
        });

        // custom_model_data boolean form: checks NBT flags[index] (default index=0)
        ItemPropertyRegistry.register(CUSTOM_MODEL_DATA_BOOL, (stack, phase) -> {
            if (stack == null) return Boolean.FALSE;
            NBTTagCompound tag = stack.getTagCompound();
            if (tag == null || !tag.hasKey("CustomModelData", 10)) return Boolean.FALSE;
            NBTTagCompound cmd = tag.getCompoundTag("CustomModelData");
            if (!cmd.hasKey("flags", 11)) return Boolean.FALSE;
            int[] flags = cmd.getIntArray("flags");
            return flags.length > 0 && flags[0] != 0;
        });

        // component — placeholder, returns false
        ItemPropertyRegistry.register(COMPONENT, (stack, phase) -> Boolean.FALSE);

        // has_component — placeholder, returns false
        ItemPropertyRegistry.register(HAS_COMPONENT, (stack, phase) -> Boolean.FALSE);

        ItemPropertyRegistry.register(EXTENDED_VIEW, (stack, phase) -> {
            // Shift + GUI rendering
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            if (player == null) return Boolean.FALSE;
            return player.isSneaking() && phase == RenderPhase.ITEM_GUI;
        });

        ItemPropertyRegistry.register(FISHING_ROD_CAST, (stack, phase) -> {
            if (stack == null) return Boolean.FALSE;
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            if (player == null) return Boolean.FALSE;
            // 1.7.10: check the player's hook entity; also guard isDead because some
            // hook self-removal paths (out of range / item switch) kill the entity
            // without clearing the field, leaving a stale "ghost cast" state
            return player.fishEntity != null && !player.fishEntity.isDead;
        });

        // keybind_down — a key binding must be specified; placeholder returns false
        ItemPropertyRegistry.register(KEYBIND_DOWN, (stack, phase) -> Boolean.FALSE);

        ItemPropertyRegistry.register(VIEW_ENTITY, (stack, phase) -> {
            if (stack == null) return Boolean.FALSE;
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.renderViewEntity == null) return Boolean.FALSE;
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            return player != null && mc.renderViewEntity == player;
        });

        // CatFrame extension: 1.7.10 splash potions are the 16384 damage bit on the
        // same ItemPotion (ItemPotion.isSplash) rather than a separate item like in
        // modern versions; exposed as a boolean so the items/ decision tree can
        // branch between the drinkable and splash bottle models.
        ItemPropertyRegistry.register(CATFRAME_POTION_SPLASH, (stack, phase) ->
                stack != null && stack.getItem() instanceof ItemPotion
                        && ItemPotion.isSplash(stack.getItemDamage())
                        ? Boolean.TRUE : Boolean.FALSE);

        // ==================== Numeric properties (10) ====================

        ItemPropertyRegistry.register(DAMAGE, (stack, phase) ->
                stack != null ? stack.getItemDamage() : 0);

        // CatFrame extension: the 1.7.10 metadata (subtype id). Same value as
        // minecraft:damage, but semantically dedicated to exact meta subtype
        // matching (unflattened items like wool/log/dye) so minecraft:damage
        // keeps its wiki durability semantics (range_dispatch).
        ItemPropertyRegistry.register(CATFRAME_META, (stack, phase) ->
                stack != null ? stack.getItemDamage() : 0);

        ItemPropertyRegistry.register(COUNT, (stack, phase) ->
                stack != null ? stack.stackSize : 0);

        ItemPropertyRegistry.register(USE_DURATION, (stack, phase) -> {
            if (stack == null) return 0;
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            if (player == null || !player.isUsingItem()) return 0;
            ItemStack using = player.getItemInUse();
            if (using == null || using != stack) return 0;
            return ItemProperties.computeUseDuration(player);
        });

        ItemPropertyRegistry.register(USE_CYCLE, (stack, phase) -> {
            if (stack == null) return 0;
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            if (player == null || !player.isUsingItem()) return 0;
            ItemStack using = player.getItemInUse();
            if (using == null || using != stack) return 0;
            int remaining = player.getItemInUseCount();
            int period = 20; // default period: 20 ticks
            return remaining % period;
        });

        ItemPropertyRegistry.register(COOLDOWN, (stack, phase) -> {
            // 1.7.10 has no native cooldown system; placeholder returns 0
            return 0;
        });

        ItemPropertyRegistry.register(TIME, (stack, phase) -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.theWorld == null) return 0;
            return (int) (mc.theWorld.getWorldTime() % 24000L);
        });

        ItemPropertyRegistry.register(COMPASS, (stack, phase) -> {
            // Compass heading angle 0-1, simplified implementation
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.thePlayer == null) return 0;
            float yaw = mc.thePlayer.rotationYaw % 360.0f;
            if (yaw < 0) yaw += 360.0f;
            return (int) (yaw / 360.0f * 10000);
        });

        // crossbow/pull — placeholder, returns 0
        ItemPropertyRegistry.register(CROSSBOW_PULL, (stack, phase) -> 0);

        // custom_model_data numeric form: reads NBT floats[index]
        ItemPropertyRegistry.register(CUSTOM_MODEL_DATA_FLOAT, (stack, phase) -> {
            if (stack == null) return 0.0f;
            NBTTagCompound tag = stack.getTagCompound();
            if (tag == null || !tag.hasKey("CustomModelData", 10)) return 0.0f;
            NBTTagCompound cmd = tag.getCompoundTag("CustomModelData");
            if (!cmd.hasKey("floats", 9)) return 0.0f;
            // floats are stored as an NBTTagList of TAG_Float
            NBTTagList list = cmd.getTagList("floats", 5);
            return list.tagCount() > 0 ? list.func_150308_e(0) : 0.0f;
        });

        // ==================== Enum properties (10) ====================

        // display_context yields the modern DisplayContext vocabulary (its StringRepresentable
        // serialized name, e.g. "firstperson_righthand") — the very same value the render-side
        // display-transform lookup consumes, so selection and rendering can no longer drift apart.
        // Block phases have no display context and yield null, letting a minecraft:select fall
        // through to its fallback instead of matching an internal RenderPhase enum name.
        ItemPropertyRegistry.register(DISPLAY_CONTEXT, (stack, phase) ->
                phase != null ? phase.getDisplayContext() : null);

        // custom_model_data string form: reads NBT strings[index]
        ItemPropertyRegistry.register(CUSTOM_MODEL_DATA_STRING, (stack, phase) -> {
            if (stack == null) return "";
            NBTTagCompound tag = stack.getTagCompound();
            if (tag == null || !tag.hasKey("CustomModelData", 10)) return "";
            NBTTagCompound cmd = tag.getCompoundTag("CustomModelData");
            if (!cmd.hasKey("strings", 9)) return "";
            NBTTagList list = cmd.getTagList("strings", 8);
            return list.tagCount() > 0 ? list.getStringTagAt(0) : "";
        });

        ItemPropertyRegistry.register(MAIN_HAND, (stack, phase) -> {
            // 1.7.10 defaults to right hand
            return "right";
        });

        ItemPropertyRegistry.register(CONTEXT_DIMENSION, (stack, phase) -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.theWorld == null) return 0;
            return mc.theWorld.provider.dimensionId;
        });

        ItemPropertyRegistry.register(CONTEXT_ENTITY_TYPE, (stack, phase) -> {
            EntityPlayer player = Minecraft.getMinecraft().thePlayer;
            if (player == null) return "unknown";
            return player.getCommandSenderName();
        });

        // block_state — placeholder, returns an empty string
        ItemPropertyRegistry.register(BLOCK_STATE, (stack, phase) -> "");

        // charge_type — crossbow projectile type; 1.7.10 has no crossbow, placeholder
        ItemPropertyRegistry.register(CHARGE_TYPE, (stack, phase) -> "none");

        // trim_material — armor trim material, placeholder
        ItemPropertyRegistry.register(TRIM_MATERIAL, (stack, phase) -> "");

        ItemPropertyRegistry.register(LOCAL_TIME, (stack, phase) -> {
            long time = System.currentTimeMillis() % 86400000L;
            int hours = (int) (time / 3600000L);
            int minutes = (int) ((time % 3600000L) / 60000L);
            return String.format("%02d:%02d", hours, minutes);
        });

        // max_damage — supplementary numeric property
        ItemPropertyRegistry.register(MAX_DAMAGE, (stack, phase) ->
                stack != null ? stack.getMaxDamage() : 0);
    }

    /**
     * Computes the raw elapsed use ticks of the player's item-in-use, matching the vanilla
     * 1.21.4+ {@code use_duration} semantics; normalization is left to the JSON-side
     * {@code scale} (bow: 0.05, full draw = 20 ticks).
     * <p>
     * In 1.7.10 {@code itemInUseCount} counts down from maxItemUseDuration,
     * so elapsed = maxDuration - remaining.
     */
    static int computeUseDuration(EntityPlayer player) {
        ItemStack usingItem = player.getItemInUse();
        if (usingItem == null) return 0;
        int maxDuration = usingItem.getMaxItemUseDuration();
        if (maxDuration <= 0) return 0;
        int remaining = player.getItemInUseCount();
        return Math.max(0, maxDuration - remaining);
    }
}
