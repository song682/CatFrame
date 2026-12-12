package decok.dfcdvadstf.catframe.ui.components.toast;

import decok.dfcdvadstf.catframe.resources.TextureLocation;
import decok.dfcdvadstf.catframe.ui.GuiGraphicsExtractor;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * <p>
 * System Toast — for system notifications, error messages, etc.
 * </p>
 */
public class SystemToast extends BaseToast {

    private static final ResourceLocation SYSTEM_TOAST_TEXTURE =
            TextureLocation.set("catframe", "gui/sprites/toast/system").build();

    /** System icon texture */
    private static final ResourceLocation SYSTEM_ICON_TEXTURE =
            TextureLocation.set("catframe", "gui/sprites/toast/icons/system").build();

    private final SystemToastId id;
    private String title;
    private List<String> messageLines;
    private long lastChanged;
    private boolean changed;
    private boolean forceHide;

    public SystemToast(SystemToastId id, String title, String message) {
        this.id = id;
        this.title = title;
        setBackgroundTexture(SYSTEM_TOAST_TEXTURE);
        // The icon slot itself is owned by BaseToast; the system glyph is just its texture
        setIconTexture(SYSTEM_ICON_TEXTURE);
        this.messageLines = splitText(message != null ? message : "", 180);
        relayout();
    }

    @Override
    protected void onLayoutChanged() {
        relayout();
    }

    /**
     * Recompute the size from the current title, wrapped message and icon slot.
     */
    private void relayout() {
        int titleWidth = title != null ? mc.fontRenderer.getStringWidth(title) : 0;
        int messageWidth = 0;
        if (messageLines != null) {
            for (String line : messageLines) {
                messageWidth = Math.max(messageWidth, mc.fontRenderer.getStringWidth(line));
            }
        }
        this.width = Math.max(160, getContentLeft() + Math.max(titleWidth, messageWidth) + getContentRight());
        this.height = 20 + Math.max(messageLines == null ? 0 : messageLines.size(), 1) * 12;
    }

    private List<String> splitText(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        FontRenderer font = mc.fontRenderer;

        if (text.isEmpty()) return lines;

        String[] words = text.split(" ");
        StringBuilder currentLine = new StringBuilder();

        for (String word : words) {
            String testLine = currentLine.length() == 0 ? word : currentLine + " " + word;
            if (font.getStringWidth(testLine) > maxWidth) {
                if (currentLine.length() > 0) {
                    lines.add(currentLine.toString());
                    currentLine = new StringBuilder(word);
                } else {
                    lines.add(word);
                }
            } else {
                if (currentLine.length() > 0) currentLine.append(" ");
                currentLine.append(word);
            }
        }

        if (currentLine.length() > 0) lines.add(currentLine.toString());
        return lines;
    }

    @Override
    public void update(ToastManager manager, long fullyVisibleForMs) {
        if (changed) {
            lastChanged = fullyVisibleForMs;
            changed = false;
        }

        long timeSinceUpdate = fullyVisibleForMs - lastChanged;
        wantedVisibility = !forceHide && timeSinceUpdate < id.displayTime ?
            Visibility.SHOW : Visibility.HIDE;
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, FontRenderer fontRenderer, long fullyVisibleForMs) {
        int textX = getContentLeft();
        int titleY = messageLines.isEmpty() ? 12 : 7;
        graphics.text(fontRenderer, title, textX, titleY, 0xFFFFFF, false);

        for (int i = 0; i < messageLines.size(); i++) {
            int lineY = 18 + i * 12;
            graphics.text(fontRenderer, messageLines.get(i), textX, lineY, 0x555555, false);
        }
    }

    @Override
    public Object getToken() {
        return id;
    }

    public void forceHide() {
        this.forceHide = true;
    }

    public void reset(String title, String message) {
        this.title = title;
        this.messageLines = splitText(message != null ? message : "", 180);
        this.changed = true;
        relayout();
    }

    public static void add(ToastManager toastManager, SystemToastId id, String title, String message) {
        toastManager.addToast(new SystemToast(id, title, message));
    }

    public static void addOrUpdate(ToastManager toastManager, SystemToastId id, String title, String message) {
        SystemToast toast = toastManager.getToast(SystemToast.class, id);
        if (toast == null) {
            add(toastManager, id, title, message);
        } else {
            toast.reset(title, message);
        }
    }

    public static class SystemToastId {
        private final long displayTime;

        public SystemToastId(long displayTime) {
            this.displayTime = displayTime;
        }

        public SystemToastId() {
            this(5000L);
        }
    }
}
