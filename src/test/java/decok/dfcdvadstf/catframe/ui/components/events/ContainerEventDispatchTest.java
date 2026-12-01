package decok.dfcdvadstf.catframe.ui.components.events;

import decok.dfcdvadstf.catframe.ui.navigation.ScreenRectangle;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ContainerEventDispatchTest {

    @Test
    public void mouseDispatchUsesRenamedCallbackAndPreservesFocusBehavior() {
        RecordingWidget widget = new RecordingWidget();
        TestContainer container = new TestContainer(widget);

        container.dispatchMouseClicked(4, 7, 0);

        assertEquals(1, widget.mouseClicks);
        assertEquals(4, widget.mouseX);
        assertEquals(7, widget.mouseY);
        assertEquals(0, widget.mouseButton);
        assertSame(widget, container.getFocused());
        assertTrue(container.isDragging());
    }

    @Test
    public void keyDispatchUsesRenamedCallbackOnFocusedChild() {
        RecordingWidget widget = new RecordingWidget();
        TestContainer container = new TestContainer(widget);
        container.setFocused(widget);

        container.dispatchKeyTyped('a', 30);

        assertEquals(1, widget.keyTypes);
        assertEquals('a', widget.typedChar);
        assertEquals(30, widget.keyCode);
        assertTrue(widget.isFocused());
        assertFalse(container.isDragging());
    }

    private static final class RecordingWidget implements GuiEventListener {
        private int mouseClicks;
        private int mouseX;
        private int mouseY;
        private int mouseButton;
        private int keyTypes;
        private char typedChar;
        private int keyCode;
        private boolean focused;

        @Override
        public void onMouseClicked(int mouseX, int mouseY, int mouseButton) {
            this.mouseClicks++;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
            this.mouseButton = mouseButton;
        }

        @Override
        public void onKeyTyped(char typedChar, int keyCode) {
            this.keyTypes++;
            this.typedChar = typedChar;
            this.keyCode = keyCode;
        }

        @Override
        public int getX() {
            return 0;
        }

        @Override
        public void setX(int x) {
        }

        @Override
        public int getY() {
            return 0;
        }

        @Override
        public void setY(int y) {
        }

        @Override
        public int getWidth() {
            return 10;
        }

        @Override
        public int getHeight() {
            return 10;
        }

        @Override
        public boolean isVisible() {
            return true;
        }

        @Override
        public void setVisible(boolean visible) {
        }

        @Override
        public boolean isActive() {
            return true;
        }

        @Override
        public void setActive(boolean active) {
        }

        @Override
        public boolean isFocused() {
            return this.focused;
        }

        @Override
        public void setFocused(boolean focused) {
            this.focused = focused;
        }

        @Override
        public ScreenRectangle getRectangle() {
            return new ScreenRectangle(0, 0, 10, 10);
        }
    }

    private static final class TestContainer implements ContainerEventHandler {
        private final List<GuiEventListener> children;
        private GuiEventListener focused;
        private boolean dragging;

        private TestContainer(GuiEventListener child) {
            this.children = Arrays.asList(child);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return this.children;
        }

        @Override
        public int getX() {
            return 0;
        }

        @Override
        public void setX(int x) {
        }

        @Override
        public int getY() {
            return 0;
        }

        @Override
        public void setY(int y) {
        }

        @Override
        public int getWidth() {
            return 10;
        }

        @Override
        public int getHeight() {
            return 10;
        }

        @Override
        public boolean isVisible() {
            return true;
        }

        @Override
        public void setVisible(boolean visible) {
        }

        @Override
        public boolean isActive() {
            return true;
        }

        @Override
        public void setActive(boolean active) {
        }

        @Override
        public GuiEventListener getFocused() {
            return this.focused;
        }

        @Override
        public void setFocused(GuiEventListener focused) {
            if (this.focused != null) {
                this.focused.setFocused(false);
            }
            this.focused = focused;
            if (focused != null) {
                focused.setFocused(true);
            }
        }

        @Override
        public boolean isDragging() {
            return this.dragging;
        }

        @Override
        public void setDragging(boolean dragging) {
            this.dragging = dragging;
        }
    }
}
