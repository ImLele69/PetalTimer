package it.gabrieledev.petaltimer;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

// a rose under a glass bell made of block displays, standing on the centre of the top face of a block.
// geometry is in rose units (the bell is about one unit tall) times scale. petals are listed in falling order,
// outer ring first, and petal i falls when elapsed reaches (i + 1) * duration / count
final class Rose {

    private record Pose(Vector3f pivot, Quaternionf rotation, Vector3f size, Vector3f corner) {
        Pose lerp(Pose to, float u, Vector3f drift, float tumble) {
            Vector3f p = new Vector3f(pivot).lerp(to.pivot, u).add(drift);
            Quaternionf r = new Quaternionf(rotation).slerp(to.rotation, u).rotateZ(tumble);
            return new Pose(p, r, size, corner);
        }
    }

    private record Fall(int petal, long startTick) {
    }

    private static final Display.Brightness GLOW = new Display.Brightness(15, 15);
    private static final float BASE_TOP = 0.08f;
    private static final float THICK = 0.012f;
    private static final int UPDATE = 4;

    final String name;
    final String world;
    final double x, y, z;
    final float scale;
    long duration;
    long elapsed;
    boolean running;
    int fallen;

    private final List<Pose> attached = new ArrayList<>();
    private final List<Pose> landed = new ArrayList<>();
    private final List<Material> colours = new ArrayList<>();
    private final List<BlockDisplay> petals = new ArrayList<>();
    private final List<BlockDisplay> parts = new ArrayList<>();
    private BlockDisplay stem;
    private final List<BlockDisplay> leaves = new ArrayList<>();
    private final List<Fall> falling = new ArrayList<>();
    private long ticks;
    private boolean wilted;

    Rose(String name, String world, double x, double y, double z, float scale) {
        this.name = name;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.scale = scale;
        buildGeometry();
    }

    int count() {
        return attached.size();
    }

    boolean spawned() {
        return stem != null;
    }

    private void buildGeometry() {
        Random random = new Random(name.hashCode());
        Vector3f centre = new Vector3f(0, 0.68f, 0);
        // 21 petals in three rings. botanically wrong, cinematically correct
        int[] ringSize = {9, 7, 5};
        float[] width = {0.13f, 0.11f, 0.085f};
        float[] height = {0.13f, 0.115f, 0.10f};
        float[] tilt = {62, 36, 12};
        float[] radius = {0.04f, 0.026f, 0.01f};
        float[] lift = {-0.02f, 0f, 0.01f};
        Material[] colour = {Material.RED_CONCRETE, Material.RED_CONCRETE, Material.RED_TERRACOTTA};
        for (int ring = 0; ring < ringSize.length; ring++) {
            float offset = random.nextFloat() * 6.28f;
            for (int j = 0; j < ringSize[ring]; j++) {
                float yaw = offset + j * 6.2832f / ringSize[ring];
                Quaternionf around = new Quaternionf().rotateY(yaw);
                Quaternionf rot = new Quaternionf(around).rotateX((float) Math.toRadians(tilt[ring] + random.nextFloat() * 8 - 4));
                Vector3f pivot = around.transform(new Vector3f(0, 0, radius[ring])).add(centre).add(0, lift[ring], 0);
                Vector3f size = new Vector3f(width[ring], height[ring], THICK);
                attached.add(new Pose(pivot, rot, size, new Vector3f(-size.x / 2, 0, -THICK / 2)));
                colours.add(colour[ring]);

                float a = random.nextFloat() * 6.2832f, d = 0.06f + random.nextFloat() * 0.2f;
                Vector3f ground = new Vector3f((float) Math.cos(a) * d, BASE_TOP + THICK, (float) Math.sin(a) * d);
                Quaternionf flat = new Quaternionf().rotateY(random.nextFloat() * 6.2832f).rotateX((float) Math.toRadians(90));
                landed.add(new Pose(ground, flat, size, new Vector3f(-size.x / 2, -size.y / 2, -THICK / 2)));
            }
        }
    }

    void spawn(World w) {
        despawn();
        Location at = new Location(w, x, y, z);
        parts.add(box(at, Material.STRIPPED_DARK_OAK_WOOD, new Vector3f(0, 0, 0), new Vector3f(0.8f, BASE_TOP, 0.8f), null));
        parts.add(box(at, Material.GOLD_BLOCK, new Vector3f(0, BASE_TOP, 0), new Vector3f(0.7f, 0.012f, 0.7f), null));
        parts.add(box(at, Material.GLASS, new Vector3f(0, BASE_TOP, 0), new Vector3f(0.66f, 1.0f, 0.66f), null));
        parts.add(box(at, Material.GLASS, new Vector3f(0, BASE_TOP + 1.0f, 0), new Vector3f(0.46f, 0.12f, 0.46f), null));
        parts.add(box(at, Material.GOLD_BLOCK, new Vector3f(0, BASE_TOP + 1.12f, 0), new Vector3f(0.08f, 0.08f, 0.08f), null));

        stem = display(at, Material.GREEN_CONCRETE, stemPose(wilted ? 1 : 0), null);
        for (int side = 0; side < 2; side++) {
            leaves.add(display(at, Material.GREEN_CONCRETE, leafPose(side, wilted ? 1 : 0), null));
        }
        for (int i = 0; i < attached.size(); i++) {
            boolean down = i < fallen;
            Material m = wilted ? Material.BROWN_CONCRETE : colours.get(i);
            petals.add(display(at, m, transform(down ? landed.get(i) : attached.get(i)), wilted ? null : GLOW));
        }
    }

    void despawn() {
        for (BlockDisplay d : parts) {
            d.remove();
        }
        for (BlockDisplay d : petals) {
            d.remove();
        }
        for (BlockDisplay d : leaves) {
            d.remove();
        }
        if (stem != null) {
            stem.remove();
        }
        parts.clear();
        petals.clear();
        leaves.clear();
        stem = null;
        falling.clear();
    }

    // true when the last petal has just landed
    boolean tick(PetalTimer plugin, int fallTicks) {
        ticks++;
        if (!spawned()) {
            return false;
        }
        if (running && fallen < count()) {
            elapsed++;
            long due = Math.min(count(), elapsed * count() / Math.max(1, duration));
            while (fallen < due) {
                drop(plugin);
            }
        }
        boolean finished = false;
        if (ticks % UPDATE == 0) {
            for (Iterator<Fall> it = falling.iterator(); it.hasNext(); ) {
                Fall f = it.next();
                long age = ticks - f.startTick;
                float u = Math.min(1f, age / (float) fallTicks);
                BlockDisplay d = petals.get(f.petal);
                apply(d, transform(fallPose(f.petal, u)), UPDATE);
                if (u >= 1f) {
                    it.remove();
                    if (f.petal == count() - 1) {
                        finished = true;
                    }
                }
            }
        }
        World w = petals.get(0).getWorld();
        if (plugin.particles() && fallen < count() && ticks % 8 == 0) {
            Location bloom = new Location(w, x, y + 0.7 * scale, z);
            w.spawnParticle(Particle.DUST, bloom, 2, 0.12 * scale, 0.1 * scale, 0.12 * scale, 0,
                    new Particle.DustOptions(Color.fromRGB(255, 40, 70), 0.5f));
        }
        if (finished) {
            wilt();
        }
        return finished;
    }

    void drop(PetalTimer plugin) {
        if (fallen >= count()) {
            return;
        }
        int i = fallen++;
        falling.add(new Fall(i, ticks));
        World w = petals.get(i).getWorld();
        w.playSound(new Location(w, x, y + 0.7 * scale, z), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.5f, 0.6f);
        plugin.runCommands(this, plugin.onPetal());
    }

    void skip(PetalTimer plugin) {
        if (fallen < count()) {
            elapsed = Math.max(elapsed, (long) Math.ceil((fallen + 1) * (double) duration / count()));
            drop(plugin);
        }
    }

    void reset() {
        running = false;
        elapsed = 0;
        fallen = 0;
        wilted = false;
    }

    // dramatic? yes. that is the entire point of this plugin
    private void wilt() {
        wilted = true;
        running = false;
        apply(stem, stemPose(1), 40);
        for (int side = 0; side < leaves.size(); side++) {
            apply(leaves.get(side), leafPose(side, 1), 40);
        }
        for (BlockDisplay p : petals) {
            p.setBlock(Material.BROWN_CONCRETE.createBlockData());
            p.setBrightness(null);
        }
        World w = stem.getWorld();
        Location l = new Location(w, x, y + 0.5 * scale, z);
        w.playSound(l, Sound.BLOCK_GLASS_BREAK, 0.4f, 0.5f);
        w.playSound(l, Sound.BLOCK_BELL_RESONATE, 0.8f, 0.5f);
    }

    // a straight drop looked like a falling brick, so it sways and tumbles. gravity, but with feelings
    private Pose fallPose(int i, float u) {
        float e = u * u * (3 - 2 * u);
        float sway = (1 - u) * 0.07f;
        Vector3f drift = new Vector3f(sway * (float) Math.sin(u * 9.4f + i), 0, sway * (float) Math.cos(u * 7.1f + i));
        return attached.get(i).lerp(landed.get(i), e, drift, (float) Math.sin(u * 6.28f) * 0.5f * (1 - u));
    }

    private Transformation stemPose(float droop) {
        Quaternionf r = new Quaternionf().rotateX(-0.55f * droop);
        return transform(new Pose(new Vector3f(0, BASE_TOP, 0), r, new Vector3f(0.03f, 0.6f, 0.03f), new Vector3f(-0.015f, 0, -0.015f)));
    }

    private Transformation leafPose(int side, float droop) {
        float dir = side == 0 ? 1 : -1;
        Quaternionf r = new Quaternionf().rotateX(-0.55f * droop).rotateZ(dir * (0.5f + 0.5f * droop));
        Vector3f stemPoint = new Quaternionf().rotateX(-0.55f * droop).transform(new Vector3f(0, 0.25f + side * 0.08f, 0))
                .add(0, BASE_TOP, 0);
        return transform(new Pose(stemPoint, r, new Vector3f(0.13f, 0.06f, 0.01f), new Vector3f(dir > 0 ? 0 : -0.13f, 0, -0.005f)));
    }

    private Transformation transform(Pose p) {
        Vector3f t = p.rotation.transform(new Vector3f(p.corner)).add(p.pivot).mul(scale);
        return new Transformation(t, new Quaternionf(p.rotation), new Vector3f(p.size).mul(scale), new Quaternionf());
    }

    private BlockDisplay box(Location at, Material m, Vector3f bottomCentre, Vector3f size, Display.Brightness light) {
        Pose p = new Pose(bottomCentre, new Quaternionf(), size, new Vector3f(-size.x / 2, 0, -size.z / 2));
        return display(at, m, transform(p), light);
    }

    private static BlockDisplay display(Location at, Material m, Transformation t, Display.Brightness light) {
        return at.getWorld().spawn(at, BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(m.createBlockData());
            d.setTransformation(t);
            d.setShadowRadius(0);
            d.setViewRange(2f);
            if (light != null) {
                d.setBrightness(light);
            }
        });
    }

    private static void apply(Display d, Transformation t, int duration) {
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(duration);
        d.setTransformation(t);
    }
}
