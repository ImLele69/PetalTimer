package it.gabrieledev.petaltimer;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PetalTimer extends JavaPlugin implements TabExecutor, Listener {

    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern DURATION = Pattern.compile("(\\d+)([smhd])");
    private static final List<String> SUBCOMMANDS = List.of(
            "create", "start", "pause", "resume", "skip", "reset", "remove", "list", "reload");

    private final Map<String, Rose> roses = new LinkedHashMap<>();
    private File store;
    private int fallTicks;
    private boolean particles;
    private List<String> onPetal;
    private List<String> onLastPetal;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        readConfig();
        store = new File(getDataFolder(), "roses.yml");
        load();
        for (Rose r : roses.values()) {
            World w = Bukkit.getWorld(r.world);
            if (w != null) {
                show(r, w);
            }
        }
        getCommand("rose").setExecutor(this);
        getCommand("rose").setTabCompleter(this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::tick, 1, 1);
        getServer().getScheduler().runTaskTimer(this, this::save, 20 * 60, 20 * 60);
    }

    @Override
    public void onDisable() {
        save();
        for (Rose r : roses.values()) {
            r.despawn();
        }
    }

    private void readConfig() {
        reloadConfig();
        fallTicks = Math.max(4, (int) Math.round(getConfig().getDouble("fall-seconds", 3.5) * 20));
        particles = getConfig().getBoolean("particles", true);
        onPetal = getConfig().getStringList("on-petal");
        onLastPetal = getConfig().getStringList("on-last-petal");
    }

    boolean particles() {
        return particles;
    }

    List<String> onPetal() {
        return onPetal;
    }

    private void tick() {
        for (Rose r : roses.values()) {
            if (r.tick(this, fallTicks)) {
                runCommands(r, onLastPetal);
                save();
            }
        }
    }

    void runCommands(Rose r, List<String> commands) {
        World w = Bukkit.getWorld(r.world);
        for (String c : commands) {
            String line = c.replace("{rose}", r.name)
                    .replace("{petals}", String.valueOf(r.count() - r.fallen))
                    .replace("{world}", w != null ? w.getKey().toString() : r.world)
                    .replace("{x}", String.valueOf(r.x))
                    .replace("{y}", String.valueOf(r.y))
                    .replace("{z}", String.valueOf(r.z));
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
        }
    }

    private void show(Rose r, World w) {
        // a countdown that stops when nobody is around is not a countdown, so the chunk stays loaded
        w.addPluginChunkTicket((int) Math.floor(r.x) >> 4, (int) Math.floor(r.z) >> 4, this);
        r.spawn(w);
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        for (Rose r : roses.values()) {
            if (r.world.equals(event.getWorld().getName())) {
                show(r, event.getWorld());
            }
        }
    }

    @EventHandler
    public void onWorldUnload(WorldUnloadEvent event) {
        for (Rose r : roses.values()) {
            if (r.world.equals(event.getWorld().getName())) {
                r.despawn();
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            help(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        try {
            switch (sub) {
                case "create" -> create(sender, args);
                case "start" -> {
                    Rose r = rose(args, 1);
                    if (args.length < 3) {
                        throw new IllegalArgumentException("Missing duration: 30s, 10m, 2h, 7d.");
                    }
                    r.reset();
                    r.duration = ticks(args[2]);
                    r.running = true;
                    World w = Bukkit.getWorld(r.world);
                    if (w != null) {
                        r.spawn(w);
                    }
                    sender.sendMessage("Rose " + r.name + " drops " + r.count() + " petals over " + args[2] + ".");
                }
                case "pause" -> {
                    rose(args, 1).running = false;
                    sender.sendMessage("Paused.");
                }
                case "resume" -> {
                    Rose r = rose(args, 1);
                    r.running = r.duration > 0 && r.fallen < r.count();
                    sender.sendMessage(r.running ? "Resumed." : "Nothing to resume.");
                }
                case "skip" -> {
                    Rose r = rose(args, 1);
                    int n = args.length > 2 ? Integer.parseInt(args[2]) : 1;
                    if (r.duration <= 0) {
                        r.duration = 20L * 60;
                    }
                    for (int i = 0; i < n; i++) {
                        r.skip(this);
                    }
                    sender.sendMessage("Petals left: " + (r.count() - r.fallen) + ".");
                }
                case "reset" -> {
                    Rose r = rose(args, 1);
                    r.reset();
                    World w = Bukkit.getWorld(r.world);
                    if (w != null) {
                        r.spawn(w);
                    }
                    sender.sendMessage("Rose " + r.name + " is whole again.");
                }
                case "remove" -> {
                    Rose r = rose(args, 1);
                    r.despawn();
                    roses.remove(r.name);
                    World w = Bukkit.getWorld(r.world);
                    if (w != null) {
                        w.removePluginChunkTicket((int) Math.floor(r.x) >> 4, (int) Math.floor(r.z) >> 4, this);
                    }
                    sender.sendMessage("Removed.");
                }
                case "list" -> {
                    if (roses.isEmpty()) {
                        sender.sendMessage("No roses.");
                    }
                    for (Rose r : roses.values()) {
                        sender.sendMessage(r.name + ": " + (r.count() - r.fallen) + "/" + r.count() + " petals, "
                                + (r.running ? human(r.duration - r.elapsed) + " left" : "stopped"));
                    }
                }
                case "reload" -> {
                    readConfig();
                    sender.sendMessage("Config reloaded.");
                }
                default -> help(sender);
            }
        } catch (NumberFormatException e) {
            sender.sendMessage("§cBad number.");
        } catch (IllegalArgumentException e) {
            sender.sendMessage("§c" + e.getMessage());
        }
        save();
        return true;
    }

    private void create(CommandSender sender, String[] args) {
        String name = name(args, 1);
        if (roses.containsKey(name)) {
            throw new IllegalArgumentException("There's already a rose called " + name + ".");
        }
        World w;
        double x, y, z;
        float scale;
        if (args.length >= 6) {
            w = Bukkit.getWorld(args[2]);
            if (w == null) {
                throw new IllegalArgumentException("Unknown world: " + args[2]);
            }
            x = Double.parseDouble(args[3]);
            y = Double.parseDouble(args[4]);
            z = Double.parseDouble(args[5]);
            scale = args.length > 6 ? Float.parseFloat(args[6]) : 1f;
        } else if (sender instanceof Player p) {
            Block b = p.getTargetBlockExact(10);
            if (b == null) {
                throw new IllegalArgumentException("Look at the block the rose goes on.");
            }
            w = b.getWorld();
            x = b.getX() + 0.5;
            y = b.getY() + 1;
            z = b.getZ() + 0.5;
            scale = args.length > 2 ? Float.parseFloat(args[2]) : 1f;
        } else {
            throw new IllegalArgumentException("From the console: create <name> <world> x y z [scale]");
        }
        if (scale < 0.25f || scale > 8f) {
            throw new IllegalArgumentException("Scale goes from 0.25 to 8.");
        }
        Rose r = new Rose(name, w.getName(), x, y, z, scale);
        roses.put(name, r);
        show(r, w);
        sender.sendMessage("Rose " + name + " created, " + r.count() + " petals. Start it with /rose start " + name + " <duration>.");
    }

    static long ticks(String text) {
        Matcher m = DURATION.matcher(text.toLowerCase(Locale.ROOT));
        if (!m.matches()) {
            throw new IllegalArgumentException("Bad duration, use 30s, 10m, 2h or 7d.");
        }
        long n = Long.parseLong(m.group(1));
        long seconds = switch (m.group(2)) {
            case "s" -> n;
            case "m" -> n * 60;
            case "h" -> n * 3600;
            default -> n * 86400;
        };
        if (seconds < 5) {
            throw new IllegalArgumentException("At least 5 seconds.");
        }
        return seconds * 20;
    }

    private static String human(long ticks) {
        long s = Math.max(0, ticks / 20);
        if (s >= 86400) {
            return (s / 86400) + "d " + (s % 86400 / 3600) + "h";
        }
        if (s >= 3600) {
            return (s / 3600) + "h " + (s % 3600 / 60) + "m";
        }
        return (s / 60) + "m " + (s % 60) + "s";
    }

    private void load() {
        if (!store.exists()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(store);
        long now = System.currentTimeMillis();
        boolean offline = getConfig().getBoolean("count-offline", true);
        for (String key : yml.getKeys(false)) {
            ConfigurationSection s = yml.getConfigurationSection(key);
            Rose r = new Rose(key, s.getString("world"), s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                    (float) s.getDouble("scale", 1));
            r.duration = s.getLong("duration");
            r.elapsed = s.getLong("elapsed");
            r.running = s.getBoolean("running");
            r.fallen = Math.min(r.count(), s.getInt("fallen"));
            // the server was off, time wasn't
            if (r.running && offline) {
                r.elapsed += Math.max(0, now - s.getLong("saved-at", now)) / 50;
            }
            roses.put(key, r);
        }
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        long now = System.currentTimeMillis();
        for (Rose r : roses.values()) {
            ConfigurationSection s = yml.createSection(r.name);
            s.set("world", r.world);
            s.set("x", r.x);
            s.set("y", r.y);
            s.set("z", r.z);
            s.set("scale", r.scale);
            s.set("duration", r.duration);
            s.set("elapsed", r.elapsed);
            s.set("running", r.running);
            s.set("fallen", r.fallen);
            s.set("saved-at", now);
        }
        try {
            yml.save(store);
        } catch (IOException e) {
            getLogger().warning("Can't save roses.yml: " + e.getMessage());
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(SUBCOMMANDS, args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && !sub.equals("create") && !sub.equals("list") && !sub.equals("reload")) {
            return filter(new ArrayList<>(roses.keySet()), args[1]);
        }
        if (args.length == 3 && sub.equals("start")) {
            return filter(List.of("30s", "5m", "1h", "1d", "7d"), args[2]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(lower)).sorted().toList();
    }

    private void help(CommandSender s) {
        s.sendMessage("/rose create <name> [scale]   look at the block it goes on");
        s.sendMessage("/rose start <name> <30s|10m|2h|7d>   petals fall over that time");
        s.sendMessage("/rose pause | resume | skip [n] | reset | remove <name>");
        s.sendMessage("/rose list   /rose reload");
        s.sendMessage("From the console: create <name> <world> x y z [scale]");
    }

    private static String name(String[] args, int i) {
        if (args.length <= i) {
            throw new IllegalArgumentException("Missing name.");
        }
        String name = args[i].toLowerCase(Locale.ROOT);
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Bad name: letters, digits, _ and -, up to 32.");
        }
        return name;
    }

    private Rose rose(String[] args, int i) {
        String name = name(args, i);
        Rose r = roses.get(name);
        if (r == null) {
            throw new IllegalArgumentException("No rose called " + name + ".");
        }
        return r;
    }
}
