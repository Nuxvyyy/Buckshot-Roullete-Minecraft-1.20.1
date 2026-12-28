package id.gw.peluru;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

import java.util.*;

public class TableBlockEntity extends BlockEntity {
    public static final int LOBBY = 0, PLAY = 1, OVER = 2;
    public static final int ANIM_NONE = 0, ANIM_LOAD = 1, ANIM_SHOOT = 2, ANIM_ITEM = 3, ANIM_EJECT = 4;
    public static final int SHOOT = 0, USE = 1, ADD_BOT = 2, START = 3, QUIT = 4;
    public static final int TURN_TICKS = 600; // 30 detik
    public static final double RADIUS = 2.6;
    private static final int[] ORDER = {0, 4, 2, 6, 1, 5, 3, 7};

    public static class Seat {
        public UUID id; // null = bot
        public String name;
        public int pos, hp, wins, cuff;
        public final List<Integer> items = new ArrayList<>();
        private ArmorStandEntity chair;
    }

    public final List<Seat> seats = new ArrayList<>(); // urut posisi = urutan giliran
    public int phase = LOBBY, turn, round, maxHp, anim, animSeat, animTarget, animItem, liveCount, blankCount;
    public long animStart, turnEnd;
    public boolean animLive, sawed;
    public final List<String> log = new ArrayList<>();

    private final List<Boolean> shells = new ArrayList<>();
    private final Map<Integer, Set<Integer>> botKnows = new HashMap<>();
    private int next, wait, botDelay, stealFrom = -1;
    private Runnable pending;

    public TableBlockEntity(BlockPos pos, BlockState state) { super(Peluru.TABLE_ENTITY, pos, state); }

    private Random rng() { return world.random; }

    public int indexOf(UUID id) {
        for (int i = 0; i < seats.size(); i++) if (id.equals(seats.get(i).id)) return i;
        return -1;
    }

    // ---------- kursi ----------
    public void join(ServerPlayerEntity p) {
        if (indexOf(p.getUuid()) < 0) {
            if (phase != LOBBY || seats.size() >= 8) {
                p.sendMessage(Text.literal("Meja penuh / game sudah jalan."), true);
                return;
            }
            Seat s = addSeat(p.getUuid(), p.getGameProfile().getName());
            sit(p, s);
        }
        send(p, indexOf(p.getUuid()), "", true);
        update();
    }

    private Seat addSeat(UUID id, String name) {
        Seat s = new Seat();
        s.id = id;
        s.name = name;
        for (int candidate : ORDER)
            if (seats.stream().noneMatch(o -> o.pos == candidate)) { s.pos = candidate; break; }
        seats.add(s);
        seats.sort(Comparator.comparingInt(o -> o.pos));
        say(name + " duduk.");
        return s;
    }

    private void sit(ServerPlayerEntity p, Seat s) {
        double a = s.pos * Math.PI / 4;
        double x = pos.getX() + 0.5 + Math.sin(a) * RADIUS, z = pos.getZ() + 0.5 + Math.cos(a) * RADIUS;
        if (s.chair == null || s.chair.isRemoved()) {
            ArmorStandEntity chair = new ArmorStandEntity(EntityType.ARMOR_STAND, world);
            NbtCompound n = new NbtCompound();
            n.putBoolean("Marker", true);
            n.putBoolean("Invisible", true);
            n.putBoolean("NoGravity", true);
            chair.readNbt(n);
            chair.refreshPositionAndAngles(x, pos.getY() + 0.5, z, 180 - s.pos * 45, 0);
            chair.addCommandTag("peluru_seat");
            world.spawnEntity(chair);
            s.chair = chair;
        }
        p.teleport((ServerWorld) world, x, pos.getY() + 0.5, z, 180 - s.pos * 45, 15);
        p.startRiding(s.chair, true);
    }

    private void remove(Seat s) {
        if (s.chair != null) s.chair.discard();
        s.chair = null;
    }

    public void reset() {
        for (Seat s : seats) {
            ServerPlayerEntity p = player(s);
            if (p != null) send(p, -1, "", false);
            remove(s);
        }
        seats.clear();
        log.clear();
        phase = LOBBY;
        anim = ANIM_NONE;
        wait = botDelay = 0;
        stealFrom = -1;
        pending = null;
        update();
    }

    // ---------- aksi ----------
    public void act(ServerPlayerEntity p, int action, int arg, int target) {
        int me = indexOf(p.getUuid());
        if (me < 0) return;
        if (action == QUIT) {
            if (phase == PLAY) { toBot(seats.get(me)); send(p, -1, "", false); if (noHumans()) reset(); }
            else reset();
            return;
        }
        if (phase == LOBBY) {
            if (action == ADD_BOT && seats.size() < 8) addSeat(null, "BANDAR " + (seats.size() + 1));
            if (action == START && seats.size() >= 2) start();
            update();
            return;
        }
        if (phase != PLAY || me != turn || wait > 0 || target < 0 || target >= seats.size()) return;
        perform(me, action, arg, target);
        update();
    }

    private void perform(int me, int action, int arg, int target) {
        Seat s = seats.get(me), t = seats.get(target);
        if (t.hp <= 0) return;
        if (action == SHOOT) { shoot(me, target); return; }
        if (action != USE) return;
        // saat adrenalin aktif, arg adalah indeks item milik korban
        boolean stealing = stealFrom >= 0;
        Seat owner = stealing ? seats.get(stealFrom) : s;
        if (arg < 0 || arg >= owner.items.size()) return;
        int item = owner.items.get(arg);
        if (stealing && item == 7) return;
        if (item == 2 && sawed) return;
        if (item == 3 && (target == me || t.cuff != 0)) return;
        if (item == 7 && (target == me || t.items.stream().noneMatch(x -> x != 7))) return;
        owner.items.remove(arg);
        stealFrom = -1;
        use(me, item, target);
    }

    private void use(int me, int item, int target) {
        Seat s = seats.get(me);
        animate(ANIM_ITEM, me, target, item, 20);
        switch (item) {
            case 0 -> {
                if (s.id == null) botKnows.computeIfAbsent(me, k -> new HashSet<>()).add(next);
                else tell(s, "Peluru di kamar: " + kind(shells.get(next)));
                sound(SoundEvents.BLOCK_CHAIN_PLACE, 1.6f);
                say(s.name + " mengintip kamar peluru.");
            }
            case 1 -> {
                boolean live = shells.get(next++);
                animate(ANIM_EJECT, me, me, item, 24);
                animLive = live;
                sound(SoundEvents.ITEM_CROSSBOW_LOADING_END, 0.8f);
                say(s.name + " membuang peluru " + kind(live) + ".");
                if (next >= shells.size()) pending = this::load;
            }
            case 2 -> { sawed = true; sound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 0.7f); say(s.name + " menggergaji laras. Damage x2!"); }
            case 3 -> { seats.get(target).cuff = 2; sound(SoundEvents.BLOCK_CHAIN_PLACE, 0.6f); say(seats.get(target).name + " diborgol."); }
            case 4 -> { s.hp = Math.min(maxHp, s.hp + 1); sound(SoundEvents.ITEM_FLINTANDSTEEL_USE, 1f); say(s.name + " merokok. +1 charge."); }
            case 5 -> { shells.set(next, !shells.get(next)); sound(SoundEvents.BLOCK_LEVER_CLICK, 0.6f); say(s.name + " membalik peluru."); }
            case 6 -> {
                String info = "Telepon: sayang sekali...";
                if (shells.size() - next > 1) {
                    int i = next + 1 + rng().nextInt(shells.size() - next - 1);
                    if (s.id == null) botKnows.computeIfAbsent(me, k -> new HashSet<>()).add(i);
                    info = "Telepon: peluru ke-" + (i - next + 1) + " itu " + kind(shells.get(i));
                }
                tell(s, info);
                say(s.name + " menelepon seseorang.");
            }
            case 7 -> { stealFrom = target; say(s.name + " siap mencuri item " + seats.get(target).name + "."); }
            case 8 -> {
                if (rng().nextInt(100) < 40) { s.hp = Math.min(maxHp, s.hp + 2); say(s.name + " minum obat. +2 charge!"); }
                else { s.hp--; say(s.name + " keracunan obat. -1 charge."); }
                sound(SoundEvents.ENTITY_GENERIC_DRINK, 0.8f);
                if (s.hp <= 0 && !checkRound()) { passTurn(); }
            }
        }
    }

    private void shoot(int me, int target) {
        stealFrom = -1;
        boolean live = shells.get(next);
        animate(ANIM_SHOOT, me, target, 0, 44);
        animLive = live;
        sound(SoundEvents.ITEM_CROSSBOW_LOADING_END, 0.6f);
        say(seats.get(me).name + " membidik " + (me == target ? "diri sendiri..." : seats.get(target).name + "..."));
        pending = () -> {
            next++;
            Seat t = seats.get(target);
            if (live) {
                t.hp = Math.max(0, t.hp - (sawed ? 2 : 1));
                sound(SoundEvents.ENTITY_GENERIC_EXPLODE, 1.3f);
                say("DOR! " + t.name + (t.hp == 0 ? " FLATLINE." : " kena."));
            } else {
                sound(SoundEvents.BLOCK_LEVER_CLICK, 1.8f);
                say("Klik. Kosong.");
            }
            sawed = false;
            if (checkRound()) return;
            if (live || target != me || seats.get(me).hp <= 0) passTurn();
            else turnEnd = world.getTime() + TURN_TICKS;
            if (next >= shells.size()) load();
        };
    }

    private void passTurn() {
        seats.get(turn).cuff = 0;
        for (int guard = 0; guard < 32; guard++) {
            turn = (turn + 1) % seats.size();
            Seat s = seats.get(turn);
            if (s.hp <= 0) continue;
            if (s.cuff == 2) { s.cuff = 1; say(s.name + " terborgol, dilewati."); continue; }
            break;
        }
        turnEnd = world.getTime() + TURN_TICKS;
    }

    private boolean checkRound() {
        List<Seat> alive = seats.stream().filter(s -> s.hp > 0).toList();
        if (alive.size() > 1) return false;
        Seat winner = alive.get(0);
        winner.wins++;
        say(winner.name + " menang ronde " + round + "!");
        Seat best = Collections.max(seats, Comparator.comparingInt(s -> s.wins));
        boolean tie = seats.stream().filter(s -> s.wins == best.wins).count() > 1;
        if (best.wins >= 2 || (round >= 3 && !tie)) {
            phase = OVER;
            say("PEMENANG: " + best.name);
            sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        } else newRound();
        return true;
    }

    private void start() {
        phase = PLAY;
        round = 0;
        seats.forEach(s -> s.wins = 0);
        newRound();
    }

    private void newRound() {
        round++;
        maxHp = 2 + rng().nextInt(3);
        for (Seat s : seats) { s.hp = maxHp; s.items.clear(); }
        turn = rng().nextInt(seats.size());
        load();
    }

    private void load() {
        shells.clear();
        botKnows.clear();
        next = 0;
        sawed = false;
        stealFrom = -1;
        int n = Math.min(8, 2 + rng().nextInt(5) + seats.size() / 2);
        liveCount = Math.max(1, n / 2);
        blankCount = n - liveCount;
        for (int i = 0; i < n; i++) shells.add(i < liveCount);
        for (int i = n - 1; i > 0; i--) Collections.swap(shells, i, rng().nextInt(i + 1));
        int give = Math.min(4, round + 1);
        for (Seat s : seats) {
            s.cuff = 0;
            for (int i = 0; s.hp > 0 && i < give && s.items.size() < 6; i++) s.items.add(rng().nextInt(Peluru.NAMES.length));
        }
        animate(ANIM_LOAD, turn, turn, 0, 70);
        turnEnd = world.getTime() + 70 + TURN_TICKS;
        sound(SoundEvents.ITEM_CROSSBOW_LOADING_MIDDLE, 0.7f);
        say(liveCount + " peluru asli, " + blankCount + " kosong.");
    }

    // ---------- tick & bot ----------
    public static void tick(World world, BlockPos pos, BlockState state, TableBlockEntity t) {
        if (t.seats.isEmpty()) return;
        if (world.getTime() % 10 == 0) t.checkPlayers();
        if (t.seats.isEmpty()) return;
        if (t.wait > 0) {
            t.wait--;
            // tembakan diproses di tick ke-24 animasi
            if (t.pending != null && (t.anim == ANIM_SHOOT ? t.wait == 20 : t.wait == 0)) {
                Runnable r = t.pending;
                t.pending = null;
                r.run();
                t.update();
            }
            return;
        }
        if (t.phase != PLAY) return;
        if (world.getTime() > t.turnEnd) {
            t.say(t.seats.get(t.turn).name + " kehabisan waktu!");
            t.shoot(t.turn, t.turn);
            t.update();
        } else if (t.seats.get(t.turn).id == null && ++t.botDelay >= 30) {
            t.botDelay = 0;
            t.botMove();
            t.update();
        }
    }

    private void checkPlayers() {
        for (Seat s : new ArrayList<>(seats)) {
            if (s.id == null) continue;
            ServerPlayerEntity p = player(s);
            boolean gone = p == null || p.getWorld() != world || p.squaredDistanceTo(pos.toCenterPos()) > 100;
            if (!gone && phase == LOBBY && !p.hasVehicle()) gone = true; // shift = keluar
            if (!gone && phase == PLAY && !p.hasVehicle()) sit(p, s);
            if (!gone) continue;
            if (p != null) send(p, -1, "", false);
            if (phase == PLAY) toBot(s);
            else { remove(s); seats.remove(s); update(); }
        }
        if (noHumans()) reset();
    }

    private boolean noHumans() { return seats.stream().noneMatch(s -> s.id != null); }

    private void toBot(Seat s) {
        remove(s);
        s.id = null;
        say(s.name + " pergi, diganti bot.");
        update();
    }

    private void botMove() {
        Seat me = seats.get(turn);
        List<Integer> alive = new ArrayList<>();
        for (int i = 0; i < seats.size(); i++) if (i != turn && seats.get(i).hp > 0) alive.add(i);
        int foe = alive.get(rng().nextInt(alive.size()));
        if (stealFrom >= 0) {
            List<Integer> theirs = seats.get(stealFrom).items;
            for (int i = 0; i < theirs.size(); i++)
                if (theirs.get(i) != 7) { perform(turn, USE, i, foe); return; }
            stealFrom = -1;
        }
        boolean known = botKnows.getOrDefault(turn, Set.of()).contains(next);
        boolean live = known && shells.get(next);
        double p = shells.subList(next, shells.size()).stream().filter(b -> b).count() / (double) (shells.size() - next);
        boolean aggressive = live || (!known && p >= 0.5);
        int i;
        if (me.hp < maxHp && (i = me.items.indexOf(4)) >= 0) perform(turn, USE, i, turn);
        else if (!known && (i = me.items.indexOf(0)) >= 0) perform(turn, USE, i, turn);
        else if (aggressive && seats.get(foe).cuff == 0 && (i = me.items.indexOf(3)) >= 0) perform(turn, USE, i, foe);
        else if (live && !sawed && (i = me.items.indexOf(2)) >= 0) perform(turn, USE, i, turn);
        else if (known && !live && (i = me.items.indexOf(5)) >= 0) perform(turn, USE, i, turn);
        else shoot(turn, aggressive ? foe : turn);
    }

    // ---------- util ----------
    private void animate(int type, int seat, int target, int item, int ticks) {
        anim = type;
        animSeat = seat;
        animTarget = target;
        animItem = item;
        animStart = world.getTime();
        wait = ticks;
    }

    private static String kind(boolean live) { return live ? "ASLI" : "KOSONG"; }

    private ServerPlayerEntity player(Seat s) {
        return s.id == null ? null : world.getServer().getPlayerManager().getPlayer(s.id);
    }

    private void say(String text) {
        log.add(text);
        while (log.size() > 3) log.remove(0);
    }

    private void tell(Seat s, String text) {
        ServerPlayerEntity p = player(s);
        if (p != null) send(p, indexOf(s.id), text, false);
    }

    private void send(ServerPlayerEntity p, int seat, String note, boolean open) {
        PacketByteBuf b = PacketByteBufs.create();
        b.writeBlockPos(pos);
        b.writeVarInt(seat);
        b.writeString(note);
        b.writeBoolean(open);
        ServerPlayNetworking.send(p, Peluru.STATE, b);
    }

    private void sound(SoundEvent e, float pitch) {
        world.playSound(null, pos, e, SoundCategory.BLOCKS, 1f, pitch);
    }

    private void update() {
        markDirty();
        world.updateListeners(pos, getCachedState(), getCachedState(), 3);
    }

    public int stealSeat() { return stealFrom; }

    // ---------- sinkronisasi ----------
    @Override
    public NbtCompound toInitialChunkDataNbt() {
        NbtCompound n = new NbtCompound();
        int[] v = {phase, turn, round, maxHp, anim, animSeat, animTarget, animItem, liveCount, blankCount, stealFrom,
                animLive ? 1 : 0, sawed ? 1 : 0};
        n.putIntArray("v", v);
        n.putLong("animStart", animStart);
        n.putLong("turnEnd", turnEnd);
        n.putString("log", String.join("\n", log));
        NbtList list = new NbtList();
        for (Seat s : seats) {
            NbtCompound c = new NbtCompound();
            if (s.id != null) c.putUuid("id", s.id);
            c.putString("name", s.name);
            c.putIntArray("d", new int[]{s.pos, s.hp, s.wins, s.cuff});
            c.putIntArray("items", s.items.stream().mapToInt(Integer::intValue).toArray());
            list.add(c);
        }
        n.put("seats", list);
        return n;
    }

    @Override
    public void readNbt(NbtCompound n) {
        int[] v = n.getIntArray("v");
        if (v.length < 13) return;
        phase = v[0]; turn = v[1]; round = v[2]; maxHp = v[3]; anim = v[4]; animSeat = v[5]; animTarget = v[6];
        animItem = v[7]; liveCount = v[8]; blankCount = v[9]; stealFrom = v[10]; animLive = v[11] == 1; sawed = v[12] == 1;
        animStart = n.getLong("animStart");
        turnEnd = n.getLong("turnEnd");
        log.clear();
        log.addAll(Arrays.asList(n.getString("log").split("\n")));
        seats.clear();
        for (NbtElement e : n.getList("seats", NbtElement.COMPOUND_TYPE)) {
            NbtCompound c = (NbtCompound) e;
            Seat s = new Seat();
            if (c.containsUuid("id")) s.id = c.getUuid("id");
            s.name = c.getString("name");
            int[] d = c.getIntArray("d");
            s.pos = d[0]; s.hp = d[1]; s.wins = d[2]; s.cuff = d[3];
            for (int i : c.getIntArray("items")) s.items.add(i);
            seats.add(s);
        }
    }

    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() { return BlockEntityUpdateS2CPacket.create(this); }
}
