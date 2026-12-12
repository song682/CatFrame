package decok.dfcdvadstf.catframe.ui.render.state;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;

/**
 * Texture reference of a GUI element — either a {@code TextureManager} location or a raw GL texture
 * id (used by render targets such as the GUI item atlas, which never goes through the texture
 * manager).
 * <p>
 * The sort key keeps elements using the same texture adjacent in the sorted element list, which is
 * what allows {@code GuiRenderer} to batch them into a single draw.
 */
public final class GuiTextureRef {

    @Nullable
    private final ResourceLocation location;

    private final int glTextureId;

    private final String sortKey;

    private GuiTextureRef(@Nullable ResourceLocation location, int glTextureId, String sortKey) {
        this.location = location;
        this.glTextureId = glTextureId;
        this.sortKey = sortKey;
    }

    /** Texture managed by {@code TextureManager}. */
    public static GuiTextureRef of(ResourceLocation location) {
        if (location == null) {
            throw new IllegalArgumentException("Texture location must not be null");
        }
        return new GuiTextureRef(location, 0, location.toString());
    }

    /** Raw GL texture id (render target / atlas texture). */
    public static GuiTextureRef ofGlTexture(int glTextureId) {
        return new GuiTextureRef(null, glTextureId, "gl:" + glTextureId);
    }

    /** Binds this texture to the active texture unit. */
    public void bind() {
        if (location != null) {
            Minecraft.getMinecraft().getTextureManager().bindTexture(location);
        } else {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, glTextureId);
        }
    }

    /** Stable key used by the element sort comparator. */
    public String sortKey() {
        return sortKey;
    }

    @Nullable
    public ResourceLocation location() {
        return location;
    }

    public int glTextureId() {
        return glTextureId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof GuiTextureRef)) return false;
        GuiTextureRef other = (GuiTextureRef) o;
        return glTextureId == other.glTextureId
                && (location == null ? other.location == null : location.equals(other.location));
    }

    @Override
    public int hashCode() {
        return location != null ? location.hashCode() : glTextureId;
    }

    @Override
    public String toString() {
        return sortKey;
    }
}
