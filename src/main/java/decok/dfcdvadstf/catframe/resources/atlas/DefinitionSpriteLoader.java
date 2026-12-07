package decok.dfcdvadstf.catframe.resources.atlas;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import decok.dfcdvadstf.catframe.CatFrame;
import decok.dfcdvadstf.catframe.resources.atlas.source.PixelTransform;
import decok.dfcdvadstf.catframe.resources.atlas.source.SpriteRef;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.data.AnimationFrame;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decodes atlas definition sources into preloaded vanilla sprites.
 * <p>
 * Source pixels, animation metadata and pixel transforms are prepared here;
 * {@link DefinitionTextureMap} then lets the vanilla stitcher handle mipmaps,
 * layout, UVs, upload and missing-image substitution. Source lookup stays exact:
 * {@code textures/<resource path>.png}, with no alias or directory fallback.
 */
@SideOnly(Side.CLIENT)
public final class DefinitionSpriteLoader {

    private static final Gson GSON = new Gson();
    private static final int TICK_MS = 50;

    private DefinitionSpriteLoader() {
    }

    /** Returns a preloaded sprite, or null when the source is missing or cannot be decoded. */
    public static TextureAtlasSprite load(SpriteRef ref) {
        IResourceManager manager = net.minecraft.client.Minecraft.getMinecraft().getResourceManager();
        ResourceLocation resource = ref.resource();
        ResourceLocation texture = new ResourceLocation(resource.getResourceDomain(),
                "textures/" + resource.getResourcePath() + ".png");
        try {
            IResource res = manager.getResource(texture);
            BufferedImage image = ImageIO.read(res.getInputStream());
            if (image == null) {
                CatFrame.logger.warn("[DefinitionSpriteLoader] '{}' exists but ImageIO cannot decode it", texture);
                return null;
            }
            int[] frameTimes = readAnimation(manager, metaLocation(texture),
                    image.getWidth(), image.getHeight());
            return build(ref, image, frameTimes);
        } catch (IOException | RuntimeException ex) {
            CatFrame.logger.warn("[DefinitionSpriteLoader] texture error: '{}' not found / failed to decode ({}: {})",
                    ref.spriteId(), ex.getClass().getSimpleName(), ex.getMessage());
            return null;
        }
    }

    private static TextureAtlasSprite build(SpriteRef ref, BufferedImage image, int[] frameTimes) {
        String spriteId = ref.spriteId().toString();
        TextureAtlasSprite sprite = new DefinitionTextureMap.DefinitionAtlasSprite(spriteId);
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        PixelTransform transform = ref.transform();

        if (frameTimes == null) {
            PixelTransform.Result result = transform == null
                    ? new PixelTransform.Result(pixels, width, height)
                    : transform.apply(pixels, width, height);
            if (result.width == result.height) {
                sprite.loadSprite(new BufferedImage[] {toImage(result.pixels, result.width, result.height)},
                        null, false);
            } else {
                // Vanilla rejects non-square static images; definition sources have always allowed them.
                sprite.setIconWidth(result.width);
                sprite.setIconHeight(result.height);
                sprite.setFramesTextureData(Collections.singletonList(
                        new int[][] { result.pixels }));
            }
            return sprite;
        }

        int frameCount = frameTimes.length;
        int frameHeight = height / frameCount;
        int[][] frames = new int[frameCount][];
        for (int frame = 0; frame < frameCount; frame++) {
            int[] source = new int[width * frameHeight];
            for (int y = 0; y < frameHeight; y++) {
                System.arraycopy(pixels, (frame * frameHeight + y) * width, source, y * width, width);
            }
            frames[frame] = source;
        }

        if (transform != null) {
            int targetWidth = -1;
            int targetHeight = -1;
            for (int frame = 0; frame < frameCount; frame++) {
                PixelTransform.Result result = transform.apply(frames[frame], width, frameHeight);
                if (frame == 0) {
                    targetWidth = result.width;
                    targetHeight = result.height;
                    frames[frame] = result.pixels;
                } else if (result.width == targetWidth && result.height == targetHeight) {
                    frames[frame] = result.pixels;
                } else {
                    CatFrame.logger.warn("[DefinitionSpriteLoader] '{}' transformed frame {} size {}x{} != first frame {}x{}, "
                                    + "falling back to static first frame",
                            spriteId, frame, result.width, result.height, targetWidth, targetHeight);
                    sprite.setIconWidth(targetWidth);
                    sprite.setIconHeight(targetHeight);
                    sprite.setFramesTextureData(Collections.singletonList(
                            new int[][] { frames[0] }));
                    return sprite;
                }
            }
            width = targetWidth;
            height = targetHeight;
        }

        List<AnimationFrame> animationFrames = new ArrayList<>(frameCount);
        for (int frame = 0; frame < frameCount; frame++) {
            animationFrames.add(new AnimationFrame(frame, Math.max(1, frameTimes[frame] / TICK_MS)));
        }
        AnimationMetadataSection metadata = new AnimationMetadataSection(
                animationFrames, width, height, Math.max(1, frameTimes[0] / TICK_MS));

        // Vanilla derives frame count from image height / width. A temporary square canvas
        // preserves non-square transformed frames; crop the prepared mip level afterwards.
        int canvasSize = Math.max(width, height);
        BufferedImage[] canvas = new BufferedImage[] {
                new BufferedImage(canvasSize, canvasSize * frameCount, BufferedImage.TYPE_INT_ARGB)
        };
        for (int frame = 0; frame < frameCount; frame++) {
            canvas[0].setRGB(0, frame * canvasSize, width, height, frames[frame], 0, width);
        }
        sprite.loadSprite(canvas, metadata, false);
        List<int[][]> croppedFrames = new ArrayList<>(frameCount);
        for (int frame = 0; frame < frameCount; frame++) {
            int[] source = sprite.getFrameTextureData(frame)[0];
            int[] cropped = new int[width * height];
            for (int y = 0; y < height; y++) {
                System.arraycopy(source, y * canvasSize, cropped, y * width, width);
            }
            croppedFrames.add(new int[][] { cropped });
        }
        sprite.setFramesTextureData(croppedFrames);
        sprite.setIconWidth(width);
        sprite.setIconHeight(height);
        return sprite;
    }

    private static BufferedImage toImage(int[] pixels, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        return image;
    }

    private static ResourceLocation metaLocation(ResourceLocation png) {
        return new ResourceLocation(png.getResourceDomain(), png.getResourcePath() + ".mcmeta");
    }

    /** Reads per-frame durations in milliseconds; null means a static single-frame sprite. */
    private static int[] readAnimation(IResourceManager manager, ResourceLocation metaRl,
                                       int width, int height) {
        IResource meta;
        try {
            meta = manager.getResource(metaRl);
        } catch (IOException e) {
            return null;
        }
        JsonObject root;
        try {
            root = GSON.fromJson(new InputStreamReader(meta.getInputStream(), "UTF-8"), JsonObject.class);
        } catch (IOException | RuntimeException e) {
            CatFrame.logger.warn("[DefinitionSpriteLoader] '{}' malformed, treated as static: {}",
                    metaRl, e.getMessage());
            return null;
        }
        if (root == null) {
            return null;
        }
        JsonElement animation = root.get("animation");
        if (animation == null || !animation.isJsonObject()) {
            return null;
        }
        JsonObject anim = animation.getAsJsonObject();
        if (anim.has("interpolate") && anim.getAsBoolean()) {
            CatFrame.logger.debug("[DefinitionSpriteLoader] '{}' requests interpolate, not supported, ignored", metaRl);
        }
        int frameCount = height / width;
        if (frameCount <= 1) {
            return null;
        }
        int defaultTime = intOf(anim, "frametime", 1) * TICK_MS;
        int[] times = new int[frameCount];
        for (int frame = 0; frame < frameCount; frame++) {
            times[frame] = defaultTime;
        }
        JsonElement frames = anim.get("frames");
        if (frames != null && frames.isJsonArray()) {
            JsonArray frameArray = frames.getAsJsonArray();
            for (int frame = 0; frame < frameArray.size() && frame < frameCount; frame++) {
                JsonElement value = frameArray.get(frame);
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                    int index = value.getAsInt();
                    if (index >= 0 && index < frameCount) {
                        times[frame] = defaultTime;
                    }
                } else if (value.isJsonObject()) {
                    JsonObject entry = value.getAsJsonObject();
                    if (entry.has("index")) {
                        int index = intOf(entry, "index", -1);
                        if (index >= 0 && index < frameCount) {
                            times[frame] = intOf(entry, "time", 1) * TICK_MS;
                        }
                    }
                }
            }
        }
        return times;
    }

    private static int intOf(JsonObject object, String key, int fallback) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsInt() : fallback;
    }
}
