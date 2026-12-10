package decok.dfcdvadstf.catframe.recipe;

import decok.dfcdvadstf.catframe.tags.TagKey;
import decok.dfcdvadstf.catframe.tags.TagManager;
import net.minecraft.block.Block;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.oredict.OreDictionary;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;

/**
 * Shaped recipes with tags
 * 
 * Similar to Forge's ShapedOreRecipe, but uses CatFrame Tag system instead of OreDictionary
 * Supports Tag names as recipe ingredients, achieving more flexible recipe definitions
 * 
 * Usage example:
 * <pre>
 * // Using Tag name
 * new ShapedTagRecipe(new ItemStack(Blocks.chest),
 *     "###", "# #", "###",
 *     '#', "catframe:planks"
 * );
 * 
 * // Using TagKey
 * new ShapedTagRecipe(new ItemStack(Blocks.chest),
 *     "###", "# #", "###",
 *     '#', ItemTags.PLANKS
 * );
 * </pre>
 */
public class ShapedTagRecipe implements IRecipe {
    
    private static final int MAX_CRAFT_GRID_WIDTH = 3;
    private static final int MAX_CRAFT_GRID_HEIGHT = 3;
    
    private ItemStack output = null;
    private Object[] input = null;
    private int width = 0;
    private int height = 0;
    private boolean mirrored = true;
    
    /**
     * Using Block as output
     */
    public ShapedTagRecipe(Block result, Object... recipe) {
        this(new ItemStack(result), recipe);
    }
    
    /**
     * Using Item as output
     */
    public ShapedTagRecipe(Item result, Object... recipe) {
        this(new ItemStack(result), recipe);
    }
    
    /**
     * Using ItemStack as output
     */
    public ShapedTagRecipe(ItemStack result, Object... recipe) {
        output = result.copy();
        
        String shape = "";
        int idx = 0;
        
        // Check for mirrored parameter
        if (recipe[idx] instanceof Boolean) {
            mirrored = (Boolean) recipe[idx];
            if (recipe[idx + 1] instanceof Object[]) {
                recipe = (Object[]) recipe[idx + 1];
            } else {
                idx = 1;
            }
        }
        
        // Parse recipe shape
        if (recipe[idx] instanceof String[]) {
            String[] parts = ((String[]) recipe[idx++]);
            
            for (String s : parts) {
                width = s.length();
                shape += s;
            }
            
            height = parts.length;
        } else {
            while (recipe[idx] instanceof String) {
                String s = (String) recipe[idx++];
                shape += s;
                width = s.length();
                height++;
            }
        }
        
        // Validate shape
        if (width * height != shape.length()) {
            String ret = "Invalid shaped tag recipe: ";
            for (Object tmp : recipe) {
                ret += tmp + ", ";
            }
            ret += output;
            throw new RuntimeException(ret);
        }
        
        // Parse ingredient mapping
        HashMap<Character, Object> itemMap = new HashMap<Character, Object>();
        
        for (; idx < recipe.length; idx += 2) {
            Character chr = (Character) recipe[idx];
            Object in = recipe[idx + 1];
            
            itemMap.put(chr, parseIngredient(in));
        }
        
        // Build input array
        input = new Object[width * height];
        int x = 0;
        for (char chr : shape.toCharArray()) {
            input[x++] = itemMap.get(chr);
        }
    }
    
    /**
     * Parse ingredient parameters
     * Support: ItemStack, Item, Block, String (Tag/OreDict), TagKey
     */
    private Object parseIngredient(Object ingredient) {
        if (ingredient instanceof ItemStack) {
            return ((ItemStack) ingredient).copy();
        }
        
        if (ingredient instanceof Item) {
            return new ItemStack((Item) ingredient);
        }
        
        if (ingredient instanceof Block) {
            return new ItemStack((Block) ingredient, 1, OreDictionary.WILDCARD_VALUE);
        }
        
        if (ingredient instanceof TagKey) {
            @SuppressWarnings("unchecked")
            TagKey<Item> tag = (TagKey<Item>) ingredient;
            List<Item> tagItems = TagManager.itemLoader().getTagContents(tag.getLocation());
            return new ArrayList<Item>(tagItems);
        }
        
        if (ingredient instanceof String) {
            String str = (String) ingredient;
            
            // Check if is a Tag name (contains : or is a known Tag)
            if (str.contains(":")) {
                try {
                    ResourceLocation tagLocation = new ResourceLocation(str);
                    List<Item> tagItems = TagManager.itemLoader().getTagContents(tagLocation);
                    if (!tagItems.isEmpty()) {
                        return new ArrayList<Item>(tagItems);
                    }
                } catch (Exception e) {
                    // Not a valid ResourceLocation, try as OreDict
                }
            }
            
            // As OreDict name (backward compatibility)
            ArrayList<ItemStack> ores = OreDictionary.getOres(str);
            if (!ores.isEmpty()) {
                return ores;
            }
            
            // If OreDict doesn't have it, try as Tag (without namespace)
            try {
                ResourceLocation tagLocation = new ResourceLocation("catframe", str);
                List<Item> tagItems = TagManager.itemLoader().getTagContents(tagLocation);
                if (!tagItems.isEmpty()) {
                    return new ArrayList<Item>(tagItems);
                }
            } catch (Exception e) {
                // Ignore
            }
        }
        
        return ingredient;
    }
    
    @Override
    public ItemStack getCraftingResult(InventoryCrafting var1) {
        return output.copy();
    }
    
    @Override
    public int getRecipeSize() {
        return input.length;
    }
    
    @Override
    public ItemStack getRecipeOutput() {
        return output;
    }
    
    @Override
    public boolean matches(InventoryCrafting inv, World world) {
        for (int x = 0; x <= MAX_CRAFT_GRID_WIDTH - width; x++) {
            for (int y = 0; y <= MAX_CRAFT_GRID_HEIGHT - height; ++y) {
                if (checkMatch(inv, x, y, false)) {
                    return true;
                }
                
                if (mirrored && checkMatch(inv, x, y, true)) {
                    return true;
                }
            }
        }
        
        return false;
    }
    
    @SuppressWarnings("unchecked")
    private boolean checkMatch(InventoryCrafting inv, int startX, int startY, boolean mirror) {
        for (int x = 0; x < MAX_CRAFT_GRID_WIDTH; x++) {
            for (int y = 0; y < MAX_CRAFT_GRID_HEIGHT; y++) {
                int subX = x - startX;
                int subY = y - startY;
                Object target = null;
                
                if (subX >= 0 && subY >= 0 && subX < width && subY < height) {
                    if (mirror) {
                        target = input[width - subX - 1 + subY * width];
                    } else {
                        target = input[subX + subY * width];
                    }
                }
                
                ItemStack slot = inv.getStackInRowAndColumn(x, y);
                
                if (target instanceof ItemStack) {
                    // Normal ItemStack match
                    if (!itemMatches((ItemStack) target, slot, false)) {
                        return false;
                    }
                } else if (target instanceof List) {
                    // Tag or OreDict list match
                    boolean matched = false;
                    
                    if (((List<?>) target).isEmpty()) {
                        return false;
                    }
                    
                    // Check first element type
                    Object first = ((List<?>) target).get(0);
                    
                    if (first instanceof Item) {
                        // Tag contents (Item list)
                        Iterator<Item> itr = ((List<Item>) target).iterator();
                        while (itr.hasNext() && !matched) {
                            Item tagItem = itr.next();
                            if (slot != null && slot.getItem() == tagItem) {
                                matched = true;
                            }
                        }
                    } else if (first instanceof ItemStack) {
                        // OreDict contents (ItemStack list)
                        Iterator<ItemStack> itr = ((List<ItemStack>) target).iterator();
                        while (itr.hasNext() && !matched) {
                            ItemStack oreStack = itr.next();
                            if (itemMatches(oreStack, slot, false)) {
                                matched = true;
                            }
                        }
                    }
                    
                    if (!matched) {
                        return false;
                    }
                } else if (target == null && slot != null) {
                    // Recipe requires empty slot but slot has item
                    return false;
                }
            }
        }
        
        return true;
    }
    
    /**
     * Check if two ItemStacks match
     */
    private boolean itemMatches(ItemStack target, ItemStack input, boolean strict) {
        if (input == null && target != null || input != null && target == null) {
            return false;
        }
        return (target.getItem() == input.getItem() && 
                ((target.getItemDamage() == OreDictionary.WILDCARD_VALUE && !strict) || 
                 target.getItemDamage() == input.getItemDamage()));
    }
    
    public ShapedTagRecipe setMirrored(boolean mirror) {
        mirrored = mirror;
        return this;
    }
    
    /**
     * Get recipe input ingredients
     * Warning: do not modify the returned array, it affects the recipe itself
     */
    public Object[] getInput() {
        return this.input;
    }
}
