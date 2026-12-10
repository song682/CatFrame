package decok.dfcdvadstf.catframe.command;

import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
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
 * Player-only backport of the modern entity selector token grammar.
 *
 * <p>The 1.7.10 {@code PlayerSelector} predates {@code @s}, delta-coordinate
 * filtering and rotation arguments. This class keeps the existing vanilla
 * entry points intact while giving CatFrame commands the selector behaviour
 * introduced by {@code EntitySelector} in later Minecraft versions.</p>
 */
final class PlayerSelectors {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("^@([pares])(?:\\[([^ ]*)\\])?$");
    private static final Pattern LEGACY_POSITIONAL_PATTERN = Pattern.compile("[-+]?\\d+(?:,[-+]?\\d+)*");
    private static final Set<String> VALID_ARGUMENTS = new HashSet<String>(Arrays.asList(
            "r", "rm", "l", "lm", "x", "y", "z", "dx", "dy", "dz",
            "rx", "rxm", "ry", "rym", "c", "m", "team", "name"));
    private static final Set<String> WORLD_BINDING_ARGUMENTS = new HashSet<String>(Arrays.asList(
            "x", "y", "z", "dx", "dy", "dz", "rm", "r"));

    static final String PLAYERS_ONLY = "commands.catframe.execute.playersOnly";

    private PlayerSelectors() {
    }

    interface EntityCommandSender {
        EntityPlayerMP getCommandSenderEntity();
    }

    interface PositionCommandSender {
        Vec3 getCommandSenderPosition();
    }

    static EntityPlayerMP[] resolve(ICommandSender sender, String token) throws CommandException {
        if (token.startsWith("@")) {
            return matchSelector(sender, token);
        }

        EntityPlayerMP player = MinecraftServer.getServer().getConfigurationManager().func_152612_a(token);
        return player == null ? new EntityPlayerMP[0] : new EntityPlayerMP[]{player};
    }

    private static EntityPlayerMP[] matchSelector(ICommandSender sender, String token) throws CommandException {
        Matcher matcher = TOKEN_PATTERN.matcher(token);
        if (!matcher.matches() || !sender.canCommandSenderUseCommand(1, "@")) {
            return new EntityPlayerMP[0];
        }

        String type = matcher.group(1);
        if ("e".equals(type)) {
            throw new CommandException(PLAYERS_ONLY);
        }

        Map<String, String> arguments = getArgumentMap(matcher.group(2));
        EntityPlayerMP senderEntity = getCommandSenderEntity(sender);
        Vec3 senderPosition = getCommandSenderPosition(sender);
        Vec3 position = getPositionFromArguments(arguments, senderPosition);
        int blockX = getInt(arguments, "x", MathHelper.floor_double(senderPosition.xCoord));
        int blockY = getInt(arguments, "y", MathHelper.floor_double(senderPosition.yCoord));
        int blockZ = getInt(arguments, "z", MathHelper.floor_double(senderPosition.zCoord));
        AxisAlignedBB deltaBox = getDeltaBox(arguments, blockX, blockY, blockZ);

        if ("s".equals(type)) {
            if (senderEntity == null || !matches(arguments, type, senderEntity, position, deltaBox)) {
                return new EntityPlayerMP[0];
            }
            return new EntityPlayerMP[]{senderEntity};
        }

        List<EntityPlayerMP> matchingPlayers = new ArrayList<EntityPlayerMP>();
        for (World world : getWorlds(sender, arguments)) {
            if (world == null) {
                continue;
            }
            for (EntityPlayerMP player : getPlayers(world)) {
                if (matches(arguments, type, player, position, deltaBox)) {
                    matchingPlayers.add(player);
                }
            }
        }

        return applyCountAndOrder(matchingPlayers, arguments, type, sender, position);
    }

    private static List<? extends World> getWorlds(ICommandSender sender, Map<String, String> arguments) {
        if (hasWorldBindingArgument(arguments)) {
            return Collections.singletonList(sender.getEntityWorld());
        }
        return Arrays.asList(MinecraftServer.getServer().worldServers);
    }

    private static List<EntityPlayerMP> getPlayers(World world) {
        List<EntityPlayerMP> players = new ArrayList<EntityPlayerMP>();
        for (Object value : MinecraftServer.getServer().getConfigurationManager().playerEntityList) {
            EntityPlayerMP player = (EntityPlayerMP) value;
            if (player.worldObj == world) {
                players.add(player);
            }
        }
        return players;
    }

    private static boolean matches(Map<String, String> arguments, String type, EntityPlayerMP player,
                                   Vec3 position, AxisAlignedBB deltaBox) {
        if (deltaBox != null && !deltaBox.intersectsWith(player.boundingBox)) {
            return false;
        }
        if (!"a".equals(type) && !"s".equals(type) && !player.isEntityAlive()) {
            return false;
        }
        if (!matchesLevel(arguments, player)) {
            return false;
        }
        if (!matchesGameMode(arguments, player)) {
            return false;
        }
        if (!matchesTeam(arguments, player)) {
            return false;
        }
        if (!matchesName(arguments, player)) {
            return false;
        }
        if (!matchesScores(arguments, player)) {
            return false;
        }
        if (!matchesRadius(arguments, player, position)) {
            return false;
        }
        return matchesRotation(arguments, "rym", "ry", player.rotationYaw)
                && matchesRotation(arguments, "rxm", "rx", player.rotationPitch);
    }

    private static boolean matchesLevel(Map<String, String> arguments, EntityPlayerMP player) {
        int minimum = getInt(arguments, "lm", -1);
        int maximum = getInt(arguments, "l", -1);
        return (minimum <= -1 || player.experienceLevel >= minimum)
                && (maximum <= -1 || player.experienceLevel <= maximum);
    }

    private static boolean matchesGameMode(Map<String, String> arguments, EntityPlayerMP player) {
        String value = arguments.get("m");
        if (value == null) {
            return true;
        }

        boolean negated = value.startsWith("!");
        WorldSettings.GameType expected = parseGameType(negated ? value.substring(1) : value);
        WorldSettings.GameType actual = player.theItemInWorldManager.getGameType();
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

    private static boolean matchesTeam(Map<String, String> arguments, EntityPlayerMP player) {
        String value = arguments.get("team");
        if (value == null) {
            return true;
        }

        boolean negated = value.startsWith("!");
        String expected = negated ? value.substring(1) : value;
        Team team = player.getTeam();
        String actual = team == null ? "" : team.getRegisteredName();
        return actual.equals(expected) != negated;
    }

    private static boolean matchesName(Map<String, String> arguments, EntityPlayerMP player) {
        String value = arguments.get("name");
        if (value == null) {
            return true;
        }

        boolean negated = value.startsWith("!");
        String expected = negated ? value.substring(1) : value;
        return player.getCommandSenderName().equals(expected) != negated;
    }

    private static boolean matchesScores(Map<String, String> arguments, EntityPlayerMP player) {
        Map<String, Integer> scores = getScoreMap(arguments);
        if (scores.isEmpty()) {
            return true;
        }

        Scoreboard scoreboard = MinecraftServer.getServer().worldServerForDimension(0).getScoreboard();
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

            Score score = scoreboard.func_96529_a(player.getCommandSenderName(), objective);
            int actual = score.getScorePoints();
            int expected = entry.getValue();
            if (minimum ? actual < expected : actual > expected) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesRadius(Map<String, String> arguments, EntityPlayerMP player, Vec3 position) {
        int minimum = getInt(arguments, "rm", -1);
        int maximum = getInt(arguments, "r", -1);
        boolean hasMinimum = minimum >= 0;
        boolean hasMaximum = maximum >= 0;
        if (!hasMinimum && !hasMaximum) {
            return true;
        }

        double minimumSquared = Math.max(minimum, 1.0E-4D) * Math.max(minimum, 1.0E-4D);
        double maximumSquared = Math.max(maximum, 1.0E-4D) * Math.max(maximum, 1.0E-4D);
        double distanceSquared = position.squareDistanceTo(player.posX, player.posY, player.posZ);
        return (!hasMinimum || distanceSquared >= minimumSquared)
                && (!hasMaximum || distanceSquared <= maximumSquared);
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

    private static EntityPlayerMP[] applyCountAndOrder(List<EntityPlayerMP> matchingPlayers,
                                                       Map<String, String> arguments, String type,
                                                       ICommandSender sender, Vec3 position) {
        int count = getInt(arguments, "c", "a".equals(type) ? 0 : 1);

        if ("r".equals(type)) {
            Collections.shuffle(matchingPlayers);
        } else {
            Collections.sort(matchingPlayers, new Comparator<EntityPlayerMP>() {
                @Override
                public int compare(EntityPlayerMP first, EntityPlayerMP second) {
                    return Double.compare(first.getDistanceSq(position.xCoord, position.yCoord, position.zCoord),
                            second.getDistanceSq(position.xCoord, position.yCoord, position.zCoord));
                }
            });
        }

        EntityPlayerMP senderEntity = getCommandSenderEntity(sender);
        if (senderEntity != null && count == 1 && !"r".equals(type) && matchingPlayers.contains(senderEntity)) {
            matchingPlayers = new ArrayList<EntityPlayerMP>();
            matchingPlayers.add(senderEntity);
        }

        if (count != 0) {
            if (count < 0) {
                Collections.reverse(matchingPlayers);
            }
            int limit = (int) Math.min(Math.abs((long) count), matchingPlayers.size());
            matchingPlayers = new ArrayList<EntityPlayerMP>(matchingPlayers.subList(0, limit));
        }
        return matchingPlayers.toArray(new EntityPlayerMP[matchingPlayers.size()]);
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

    static int normalizeDegrees(int degrees) {
        return ((degrees % 360) + 360) % 360;
    }

    static EntityPlayerMP getCommandSenderEntity(ICommandSender sender) {
        if (sender instanceof EntityPlayerMP) {
            return (EntityPlayerMP) sender;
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
        if (sender instanceof EntityPlayerMP) {
            EntityPlayerMP player = (EntityPlayerMP) sender;
            return Vec3.createVectorHelper(player.posX, player.posY, player.posZ);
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
                throw new CommandException("commands.generic.selector_argument", entry);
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
