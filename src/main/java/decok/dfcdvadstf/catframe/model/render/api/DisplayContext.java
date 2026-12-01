package decok.dfcdvadstf.catframe.model.render.api;

import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import decok.dfcdvadstf.catframe.core.StringRepresentable;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Modern item display-context vocabulary (aligned with 1.21.2+ {@code ItemDisplayContext}).
 * <p>
 * This is the single, canonical set of names a {@code display_context} may take, both when it is
 * matched by an {@code items/} decision tree ({@code minecraft:select} {@code when} entries) and
 * when it keys the model {@code display} transform block consumed at render time. The accepted
 * values are exactly:
 * <ul>
 *   <li>{@code thirdperson_lefthand} / {@code thirdperson_righthand}</li>
 *   <li>{@code firstperson_lefthand} / {@code firstperson_righthand}</li>
 *   <li>{@code head}</li>
 *   <li>{@code gui}</li>
 *   <li>{@code ground}</li>
 *   <li>{@code fixed}</li>
 *   <li>{@code on_shelf}</li>
 * </ul>
 * <p>
 * Each constant implements {@link StringRepresentable} so its JSON-facing form is the lowercase
 * serialized name rather than the uppercase {@link Enum#name()}; the paired {@link #GSON_ADAPTER}
 * initializes a constant from that serialized name, following the modern
 * {@code StringRepresentable.fromEnum} + enum-adapter idiom.
 * <p>
 * 1.7.10 has no off-hand and no shelf, so {@link RenderPhase#getDisplayContext()} only ever yields
 * the right-hand / gui / ground / fixed / head subset at runtime; the left-hand and {@code on_shelf}
 * constants still exist so JSON authored for the modern vocabulary parses and matches.
 */
public enum DisplayContext implements StringRepresentable {

    THIRDPERSON_LEFTHAND("thirdperson_lefthand"),
    THIRDPERSON_RIGHTHAND("thirdperson_righthand"),
    FIRSTPERSON_LEFTHAND("firstperson_lefthand"),
    FIRSTPERSON_RIGHTHAND("firstperson_righthand"),
    HEAD("head"),
    GUI("gui"),
    GROUND("ground"),
    FIXED("fixed"),
    ON_SHELF("on_shelf");

    private final String serializedName;

    DisplayContext(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }

    /** Serialized-name lookup table (the {@code StringRepresentable.fromEnum} equivalent). */
    private static final Map<String, DisplayContext> BY_NAME = new HashMap<>();

    static {
        for (DisplayContext context : values()) {
            BY_NAME.put(context.serializedName, context);
        }
    }

    /**
     * Resolves a display context from its serialized name.
     *
     * @param name lowercase JSON-facing name (e.g. {@code "firstperson_righthand"}); may be {@code null}
     * @return the matching constant, or {@code null} when {@code name} is {@code null} or unknown
     */
    @Nullable
    public static DisplayContext byName(@Nullable String name) {
        return name == null ? null : BY_NAME.get(name);
    }

    /**
     * Gson adapter that (de)serializes a {@link DisplayContext} through its
     * {@link StringRepresentable#getSerializedName() serialized name}, so a JSON string such as
     * {@code "gui"} initializes {@link #GUI}. Registered on the items/ decision-tree Gson
     * (see {@code ItemStateNode.createGson()}).
     */
    public static final TypeAdapter<DisplayContext> GSON_ADAPTER = new TypeAdapter<DisplayContext>() {
        @Override
        public void write(JsonWriter out, DisplayContext value) throws IOException {
            if (value == null) {
                out.nullValue();
            } else {
                out.value(value.getSerializedName());
            }
        }

        @Override
        public DisplayContext read(JsonReader in) throws IOException {
            if (in.peek() == JsonToken.NULL) {
                in.nextNull();
                return null;
            }
            return byName(in.nextString().toLowerCase(Locale.ROOT));
        }
    }.nullSafe();
}
