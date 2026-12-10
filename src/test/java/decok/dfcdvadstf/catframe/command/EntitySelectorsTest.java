package decok.dfcdvadstf.catframe.command;

import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class EntitySelectorsTest {

    @Test
    public void parsesModernSelectorArguments() throws CommandException {
        Map<String, String> arguments = EntitySelectors.getArgumentMap(
                "r=10,c=-2,name=!Steve,score_points_min=3");

        assertEquals(4, arguments.size());
        assertEquals("10", arguments.get("r"));
        assertEquals("-2", arguments.get("c"));
        assertEquals("!Steve", arguments.get("name"));
        assertEquals("3", arguments.get("score_points_min"));
    }

    @Test
    public void recognizesEntitySelectorTokens() {
        assertTrue(EntitySelectors.isSelector("@e"));
        assertTrue(EntitySelectors.isSelector("@e[type=minecraft:zombie,c=1]"));
        assertTrue(EntitySelectors.isSelector("@s"));
    }

    @Test
    public void parsesEntityTypeArguments() throws CommandException {
        Map<String, String> arguments = EntitySelectors.getArgumentMap("type=!minecraft:zombie,c=2");

        assertEquals(2, arguments.size());
        assertEquals("!minecraft:zombie", arguments.get("type"));
        assertEquals("2", arguments.get("c"));
    }

    @Test
    public void preservesLegacyPositionalArguments() throws CommandException {
        Map<String, String> arguments = EntitySelectors.getArgumentMap("10,20,30,40,50");

        assertEquals(4, arguments.size());
        assertEquals("10", arguments.get("x"));
        assertEquals("20", arguments.get("y"));
        assertEquals("30", arguments.get("z"));
        assertEquals("40", arguments.get("r"));
    }

    @Test
    public void acceptsEmptyArgumentList() throws CommandException {
        assertTrue(EntitySelectors.getArgumentMap("").isEmpty());
        assertTrue(EntitySelectors.getArgumentMap(null).isEmpty());
    }

    @Test(expected = CommandException.class)
    public void rejectsUnknownSelectorArguments() throws CommandException {
        EntitySelectors.getArgumentMap("unknown=1");
    }

    @Test(expected = CommandException.class)
    public void rejectsUnavailableEntityTagArguments() throws CommandException {
        EntitySelectors.getArgumentMap("tag=catframe");
    }

    @Test
    public void normalizesRotationDegrees() {
        assertEquals(0, EntitySelectors.normalizeDegrees(0));
        assertEquals(0, EntitySelectors.normalizeDegrees(360));
        assertEquals(0, EntitySelectors.normalizeDegrees(-360));
        assertEquals(359, EntitySelectors.normalizeDegrees(-1));
        assertEquals(1, EntitySelectors.normalizeDegrees(721));
    }

    @Test
    public void normalizesEntityTypeNamespaces() {
        assertEquals("zombie", EntitySelectors.normalizeEntityType("minecraft:zombie"));
        assertEquals("Zombie", EntitySelectors.normalizeEntityType("Zombie"));
        assertEquals("mob", EntitySelectors.normalizeEntityType("catframe:mob"));
    }

    @Test
    public void resolvesSelectorCoordinatesLikeModernEntitySelector() throws CommandException {
        Map<String, String> arguments = EntitySelectors.getArgumentMap("x=12,y=7,z=-3");

        assertEquals(12.5D, EntitySelectors.getCoordinate(arguments, "x", 10.2D, true), 0.0D);
        assertEquals(7.0D, EntitySelectors.getCoordinate(arguments, "y", 10.2D, false), 0.0D);
        assertEquals(-2.5D, EntitySelectors.getCoordinate(arguments, "z", 10.2D, true), 0.0D);
    }

    @Test
    public void buildsDeltaBoxAcrossTheOriginBlock() {
        AxisAlignedBB box = EntitySelectors.getAABB(1, 2, 3, 2, -3, 0);

        assertEquals(1.0D, box.minX, 0.0D);
        assertEquals(-1.0D, box.minY, 0.0D);
        assertEquals(3.0D, box.minZ, 0.0D);
        assertEquals(4.0D, box.maxX, 0.0D);
        assertEquals(3.0D, box.maxY, 0.0D);
        assertEquals(4.0D, box.maxZ, 0.0D);
    }

    @Test
    public void centersNonEntitySenderPositions() {
        Vec3 position = EntitySelectors.getCommandSenderPosition(new TestSender());

        assertEquals(0.5D, position.xCoord, 0.0D);
        assertEquals(0.0D, position.yCoord, 0.0D);
        assertEquals(0.5D, position.zCoord, 0.0D);
    }

    private static final class TestSender implements ICommandSender {

        @Override
        public String getCommandSenderName() {
            return "Test";
        }

        @Override
        public IChatComponent func_145748_c_() {
            return null;
        }

        @Override
        public void addChatMessage(IChatComponent message) {
        }

        @Override
        public boolean canCommandSenderUseCommand(int level, String command) {
            return true;
        }

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return new ChunkCoordinates(0, 0, 0);
        }

        @Override
        public World getEntityWorld() {
            return null;
        }
    }
}
