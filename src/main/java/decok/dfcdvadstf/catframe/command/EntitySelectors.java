package decok.dfcdvadstf.catframe.command;

import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Backport of the modern entity selector token grammar to 1.7.10.
 *
 * <p>The vanilla {@code PlayerSelector} predates {@code @e}, {@code @s}, entity
 * type filters, delta-coordinate filtering and rotation arguments. This class
 * adds those selector semantics for CatFrame commands while retaining the
 * existing vanilla entry points.</p>
 */
final class EntitySelectors {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("^@([pares])(?:\\[([^ ]*)\\])?$");
    private static final Pattern LEGACY_POSITIONAL_PATTERN = Pattern.compile("[-+]?\\d+(?:,[-+]?\\d+)*");
    private static final Set<String> VALID_ARGUMENTS = new HashSet<String>(Arrays.asList(
            "r", "rm", "l", "lm", "x", "y", "z", "dx", "dy", "dz",
            "rx", "rxm", "ry", "rym", "c", "m", "team", "name", "type"));
    private static final Set<String> WORLD_BINDING_ARGUMENTS = new HashSet<String>(Arrays.asList(
            "x", "y", "z", "dx", "dy", "dz", "rm", "r"));

    private EntitySelectors() {
    }

    interface EntityCommandSender {
        Entity getCommandSenderEntity();
    }

    interface PositionCommandSender {
        Vec3 getCommandSenderPosition();
    }

    static Entity[] resolve(ICommandSender sender, String token) throws CommandException {
        if (token.startsWith("@")) {
            return matchSelector(sender, token);
        }

        EntityPlayerMP player = MinecraftServer.getServer().getConfigurationManager().func_152612_a(token);
        return player == null ? new Entity[0] : new Entity[]{player};
    }

    private static Entity[] matchSelector(ICommandSender sender, String token) throws CommandException {
        Matcher matcher = TOKEN_PATTERN.matcher(token);
        if (!matcher.matches() || !sender.canCommandSenderUseCommand(1, "@")) {
            return new Entity[0];
        }

        String selectorType = matcher.group(1);
        Map<String, String> arguments = getArgumentMap(matcher.group(2));
        if (!isEntityTypeValid(arguments)) {
            throw new CommandException("commands.catframe.execute.invalid_type",
                    normalizeEntityType(stripNegation(arguments.get("type"))));
        }

        Entity senderEntity = getCommandSenderEntity(sender);
        Vec3 senderPosition = getCommandSenderPosition(sender);
        Vec3 position = getPositionFromArguments(arguments, senderPosition);
        int blockX = getInt(arguments, "x", MathHelper.floor_double(senderPosition.xCoord));
        int blockY = getInt(arguments, "y", MathHelper.floor_double(senderPosition.yCoord));
        int blockZ = getInt(arguments, "z", MathHelper.floor_double(senderPosition.zCoord));
        AxisAlignedBB deltaBox = getDeltaBox(arguments, blockX, blockY, blockZ);

        if ("s".equals(selectorType)) {
            if (senderEntity == null || !matches(arguments, selectorType, senderEntity, position, deltaBox)) {
                return new Entity[0];
            }
            return new Entity[]{senderEntity};
        }

        boolean playersOnly = !"e".equals(selectorType)
                && !("r".equals(selectorType) && arguments.containsKey("type"));
        List<Entity> matchingEntities = new ArrayList<Entity>();
        for (World world : getWorlds(sender, arguments)) {
            if (world == null) {
                continue;
            }
            for (Entity entity : getEntities(world, playersOnly)) {
                if (matches(arguments, selectorType, entity, position, deltaBox)) {
                    matchingEntities.add(entity);
                }
            }
        }

        return applyCountAndOrder(matchingEntities, arguments, selectorType, sender, position);
    }

    private static List<? extends World> getWorlds(ICommandSender sender, Map<String, String> arguments) {
        if (hasWorldBindingArgument(arguments)) {
            return Collections.singletonList(sender.getEntityWorld());
        }
        return Arrays.asList(MinecraftServer.getServer().worldServers);
    }

    private static List<? extends Entity> getEntities(World world, boolean playersOnly) {
        if (playersOnly) {
            List<EntityPlayerMP> players = new ArrayList<EntityPlayerMP>();
            for (Object value : MinecraftServer.getServer().getConfigurationManager().playerEntityList) {
                EntityPlayerMP player = (EntityPlayerMP) value;
                if (player.worldObj == world) {
                    players.add(player);
                }
            }
            return players;
        }

        List<Entity> entities = new ArrayList<Entity>();
        for (Object value : world.loadedEntityList) {
            entities.add((Entity) value);
        }
        return entities;
    }

    private static boolean matches(Map<String, String> arguments, String selectorType, Entity entity,
                                   Vec3 position, AxisAlignedBB deltaBox) {
        if (deltaBox != null && !deltaBox.intersectsWith(entity.boundingBox)) {
            return false;
        }
        if (("e".equals(selectorType) || "p".equals(selectorType) || "r".equals(selectorType))
                && !entity.isEntityAlive()) {
            return false;
        }
        if (("e".equals(selectorType) || "r".equals(selectorType) || "s".equals(selectorType))
                && !matchesType(arguments, entity)) {
            return false;
        }
        if (!matchesLevel(arguments, entity)) {
            return false;
        }
        if (!matchesGameMode(arguments, entity)) {
            return false;
        }
        if (!matchesTeam(arguments, entity)) {
            return false;
        }
        if (!matchesName(arguments, entity)) {
            return false;
        }
        if (!matchesScores(arguments, entity)) {
            return false;
        }
        if (!matchesRadius(arguments, entity, position)) {
            return false;
        }
        return matchesRotation(arguments, "rym", "ry", entity.rotationYaw)
                && matchesRotation(arguments, "rxm", "rx", entity.rotationPitch);
    }

    private static boolean isEntityTypeValid(Map<String, String> arguments) {
        if (!arguments.containsKey("type")) {
            return true;
        }

        String expected = normalizeEntityType(stripNegation(arguments.get("type")));
        if ("player".equalsIgnoreCase(expected)) {
            return true;
        }
        for (Object value : EntityList.func_151515_b()) {
            if (normalizeEntityType((String) value).equalsIgnoreCase(expected)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesType(Map<String, String> arguments, Entity entity) {
        if (!arguments.containsKey("type")) {
            return true;
        }

        String value = arguments.get("type");
        boolean negated = value.startsWith("!");
        String expected = normalizeEntityType(stripNegation(value));
        boolean matched;
        if ("player".equalsIgnoreCase(expected)) {
            matched = entity instanceof EntityPlayerMP;
        } else {
            String actual = EntityList.getEntityString(entity);
            matched = actual != null && normalizeEntityType(actual).equalsIgnoreCase(expected);
        }
        return matched != negated;
    }

    private static boolean matchesLevel(Map<String, String> arguments, Entity entity) {
        if (!arguments.containsKey("lm") && !arguments.containsKey("l")) {
            return true;
        }
        if (!(entity instanceof EntityPlayerMP)) {
            return false;
        }

        EntityPlayerMP player = (EntityPlayerMP) entity;
        int minimum = getInt(arguments, "lm", -1);
        int maximum = getInt(arguments, "l", -1);
        return (minimum <= -1 || player.experienceLevel >= minimum)
                && (maximum <= -1 || player.experienceLevel <= maximum);
    }

    private static boolean matchesGameMode(Map<String, String> arguments, Entity entity) {
        if (!arguments.containsKey("m")) {
            return true;
        }
        if (!(entity instanceof EntityPlayerMP)) {
            return false;
        }

        String value = arguments.get("m");
        boolean negated = value.startsWith("!");
        WorldSettings.GameType expected = parseGameType(negated ? value.substring(1) : value);
        WorldSettings.GameType actual = ((EntityPlayerMP) entity).theItemInWorldManager.getGameType();
        return negated ? actual != expected : actual == expected;
    }

    private static WorldSettings.GameType parseGameType(String value) {
        try {
            int id = Integer.parseInt(value);
            for (WorldSettings.GameType type : WorldSettings.GameType.values()) {
                if (type.getID() == id) {
                    return type;
                }
            }
            return WorldSettings.GameType.NOT_SET;
        } catch (NumberFormatException ignored) {
            for (WorldSettings.GameType type : WorldSettings.GameType.values()) {
                if (type.getName().equals(value)) {
                    return type;
                }
            }
            return WorldSettings.GameType.NOT_SET;
        }
    }

    private static boolean matchesTeam(Map<String, String> arguments, Entity entity) {
        if (!arguments.containsKey("team")) {
            return true;
        }
        if (!(entity instanceof EntityLivingBase)) {
            return false;
        }

        String value = arguments.get("team");
        boolean negated = value.startsWith("!");
        String expected = negated ? value.substring(1) : value;
        Team team = ((EntityLivingBase) entity).getTeam();
        String actual = team == null ? "" : team.getRegisteredName();
        return actual.equals(expected) != negated;
    }

    private static boolean matchesName(Map<String, String> arguments, Entity entity) {
        if (!arguments.containsKey("name")) {
            return true;
        }

        String value = arguments.get("name");
        boolean negated = value.startsWith("!");
        String expected = negated ? value.substring(1) : value;
        return entity.getCommandSenderName().equals(expected) != negated;
    }

    private static boolean matchesScores(Map<String, String> arguments, Entity entity) {
        Map<String, Integer> scores = getScoreMap(arguments);
        if (scores.isEmpty()) {
            return true;
        }

        Scoreboard scoreboard = MinecraftServer.getServer().worldServerForDimension(0).getScoreboard();
        String scoreName = entity instanceof EntityPlayerMP
                ? entity.getCommandSenderName()
                : entity.getUniqueID().toString();
        for (Map.Entry<String, Integer> entry : scores.entrySet()) {
            String objectiveName = entry.getKey();
            boolean minimum = objectiveName.endsWith("_min") && objectiveName.length() > 4;
            if (minimum) {
                objectiveName = objectiveName.substring(0, objectiveName.length() - 4);
            }

            ScoreObjective objective = scoreboard.getObjective(objectiveName);
            if (objective == null) {
                return false;
            }

            Score score = scoreboard.func_96529_a(scoreName, objective);
            int actual = score.getScorePoints();
            int expected = entry.getValue();
            if (minimum ? actual < expected : actual > expected) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesRadius(Map<String, String> arguments, Entity entity, Vec3 position) {
        int minimum = getInt(arguments, "rm", -1);
        int maximum = getInt(arguments, "r", -1);
        boolean hasMinimum = minimum >= 0;
        boolean hasMaximum = maximum >= 0;
        if (!hasMinimum && !hasMaximum) {
            return true;
        }

        double minimumRadius = Math.max(minimum, 1.0E-4D);
        double maximumRadius = Math.max(maximum, 1.0E-4D);
        double distanceSquared = position.squareDistanceTo(entity.posX, entity.posY, entity.posZ);
        return (!hasMinimum || distanceSquared >= minimumRadius * minimumRadius)
                && (!hasMaximum || distanceSquared <= maximumRadius * maximumRadius);
    }

    private static boolean matchesRotation(Map<String, String> arguments, String minimumKey,
                                           String maximumKey, float rotation) {
        if (!arguments.containsKey(minimumKey) && !arguments.containsKey(maximumKey)) {
            return true;
        }

        int minimum = normalizeDegrees(getInt(arguments, minimumKey, 0));
        int maximum = normalizeDegrees(getInt(arguments, maximumKey, 359));
        int actual = normalizeDegrees(MathHelper.floor_double(rotation));
        return minimum > maximum
                ? actual >= minimum || actual <= maximum
                : actual >= minimum && actual <= maximum;
    }

    private static Entity[] applyCountAndOrder(List<Entity> matchingEntities,
                                               Map<String, String> arguments, String selectorType,
                                               ICommandSender sender, Vec3 position) {
        int count = getInt(arguments, "c", "a".equals(selectorType) || "e".equals(selectorType) ? 0 : 1);

        if ("r".equals(selectorType)) {
            Collections.shuffle(matchingEntities);
        } else {
            Collections.sort(matchingEntities, new Comparator<Entity>() {
                @Override
                public int compare(Entity first, Entity second) {
                    return Double.compare(first.getDistanceSq(position.xCoord, position.yCoord, position.zCoord),
                            second.getDistanceSq(position.xCoord, position.yCoord, position.zCoord));
                }
            });
        }

        Entity senderEntity = getCommandSenderEntity(sender);
        if (senderEntity != null && count == 1 && !"r".equals(selectorType) && matchingEntities.contains(senderEntity)) {
            matchingEntities = new ArrayList<Entity>();
            matchingEntities.add(senderEntity);
        }

        if (count != 0) {
            if (count < 0) {
                Collections.reverse(matchingEntities);
            }
            int limit = (int) Math.min(Math.abs((long) count), matchingEntities.size());
            matchingEntities = new ArrayList<Entity>(matchingEntities.subList(0, limit));
        }
        return matchingEntities.toArray(new Entity[matchingEntities.size()]);
    }

    private static Vec3 getPositionFromArguments(Map<String, String> arguments, Vec3 defaultPosition) {
        return Vec3.createVectorHelper(
                getCoordinate(arguments, "x", defaultPosition.xCoord, true),
                getCoordinate(arguments, "y", defaultPosition.yCoord, false),
                getCoordinate(arguments, "z", defaultPosition.zCoord, true));
    }

    static double getCoordinate(Map<String, String> arguments, String key, double defaultValue, boolean offset) {
        if (!arguments.containsKey(key)) {
            return defaultValue;
        }
        return getInt(arguments, key, MathHelper.floor_double(defaultValue)) + (offset ? 0.5D : 0.0D);
    }

    private static AxisAlignedBB getDeltaBox(Map<String, String> arguments, int blockX, int blockY, int blockZ) {
        if (!arguments.containsKey("dx") && !arguments.containsKey("dy") && !arguments.containsKey("dz")) {
            return null;
        }
        return getAABB(blockX, blockY, blockZ, getInt(arguments, "dx", 0),
                getInt(arguments, "dy", 0), getInt(arguments, "dz", 0));
    }

    static AxisAlignedBB getAABB(int x, int y, int z, int deltaX, int deltaY, int deltaZ) {
        int minX = x + (deltaX < 0 ? deltaX : 0);
        int minY = y + (deltaY < 0 ? deltaY : 0);
        int minZ = z + (deltaZ < 0 ? deltaZ : 0);
        int maxX = x + (deltaX < 0 ? 0 : deltaX) + 1;
        int maxY = y + (deltaY < 0 ? 0 : deltaY) + 1;
        int maxZ = z + (deltaZ < 0 ? 0 : deltaZ) + 1;
        return AxisAlignedBB.getBoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static boolean hasWorldBindingArgument(Map<String, String> arguments) {
        for (String argument : WORLD_BINDING_ARGUMENTS) {
            if (arguments.containsKey(argument)) {
                return true;
            }
        }
        return false;
    }

    static boolean isSelector(String token) {
        return TOKEN_PATTERN.matcher(token).matches();
    }

    static int normalizeDegrees(int degrees) {
        return ((degrees % 360) + 360) % 360;
    }

    static String normalizeEntityType(String value) {
        int separator = value.indexOf(':');
        return separator >= 0 ? value.substring(separator + 1) : value;
    }

    private static String stripNegation(String value) {
        return value.startsWith("!") ? value.substring(1) : value;
    }

    static Entity getCommandSenderEntity(ICommandSender sender) {
        if (sender instanceof Entity) {
            return (Entity) sender;
        }
        if (sender instanceof EntityCommandSender) {
            return ((EntityCommandSender) sender).getCommandSenderEntity();
        }
        return null;
    }

    static Vec3 getCommandSenderPosition(ICommandSender sender) {
        if (sender instanceof PositionCommandSender) {
            return ((PositionCommandSender) sender).getCommandSenderPosition();
        }
        if (sender instanceof Entity) {
            Entity entity = (Entity) sender;
            return Vec3.createVectorHelper(entity.posX, entity.posY, entity.posZ);
        }
        ChunkCoordinates coordinates = sender.getPlayerCoordinates();
        return Vec3.createVectorHelper(coordinates.posX + 0.5D, coordinates.posY, coordinates.posZ + 0.5D);
    }

    static Map<String, String> getArgumentMap(String argumentString) throws CommandException {
        Map<String, String> arguments = new HashMap<String, String>();
        if (argumentString == null || argumentString.isEmpty()) {
            return arguments;
        }

        if (LEGACY_POSITIONAL_PATTERN.matcher(argumentString).matches()) {
            String[] values = argumentString.split(",");
            String[] keys = {"x", "y", "z", "r"};
            for (int i = 0; i < Math.min(values.length, keys.length); i++) {
                arguments.put(keys[i], values[i]);
            }
            return arguments;
        }

        for (String entry : argumentString.split(",", -1)) {
            if (entry.isEmpty()) {
                continue;
            }
            int separator = entry.indexOf('=');
            String key = separator < 0 ? entry : entry.substring(0, separator);
            String value = separator < 0 ? "" : entry.substring(separator + 1);
            if (!isValidArgument(key)) {
                throw new CommandException("commands.catframe.execute.selector_argument", entry);
            }
            arguments.put(key, value);
        }
        return arguments;
    }

    private static boolean isValidArgument(String key) {
        return VALID_ARGUMENTS.contains(key)
                || key.length() > "score_".length() && key.startsWith("score_");
    }

    private static Map<String, Integer> getScoreMap(Map<String, String> arguments) {
        Map<String, Integer> scores = new HashMap<String, Integer>();
        for (Map.Entry<String, String> entry : arguments.entrySet()) {
            String key = entry.getKey();
            if (key.startsWith("score_") && key.length() > "score_".length()) {
                scores.put(key.substring("score_".length()), MathHelper.parseIntWithDefault(entry.getValue(), 1));
            }
        }
        return scores;
    }

    private static int getInt(Map<String, String> arguments, String key, int defaultValue) {
        return arguments.containsKey(key)
                ? MathHelper.parseIntWithDefault(arguments.get(key), defaultValue)
                : defaultValue;
    }
}
