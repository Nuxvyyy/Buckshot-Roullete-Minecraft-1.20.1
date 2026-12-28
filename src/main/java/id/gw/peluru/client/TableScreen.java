package id.gw.peluru.client;

import id.gw.peluru.Peluru;
import id.gw.peluru.TableBlockEntity;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class TableScreen extends Screen {
    private static final String[] LABEL = {"Kaca", "Bir", "Gergaji", "Borgol", "Rokok", "Balik", "Telepon", "Adrenalin", "Obat"};
    private static final String[] HELP = {"Lihat peluru di kamar.", "Buang peluru di kamar.", "Damage x2 untuk satu tembakan.",
            "Target melewatkan 1 giliran.", "Pulihkan 1 charge.", "Tukar peluru asli/kosong.", "Bocoran peluru berikutnya.",
            "Curi 1 item dari target.", "40% pulih 2 charge. Kalau gagal, hilang 1."};

    private final List<ButtonWidget> itemButtons = new ArrayList<>();
    private final List<Integer> itemTypes = new ArrayList<>();
    private int target = -1;
    private String seen = "";

    TableScreen() { super(Text.literal("Peluru Taruhan")); }

    private void send(int action, int arg, int to) {
        PacketByteBuf b = PacketByteBufs.create();
        b.writeBlockPos(PeluruClient.pos);
        b.writeVarInt(action);
        b.writeVarInt(arg);
        b.writeVarInt(Math.max(0, to));
        ClientPlayNetworking.send(Peluru.ACTION, b);
    }

    private ButtonWidget add(String label, int x, int y, int w, boolean active, Runnable run) {
        ButtonWidget b = ButtonWidget.builder(Text.literal(label), v -> run.run()).dimensions(x, y, w, 20).build();
        b.active = active;
        return addDrawableChild(b);
    }

    private String signature(TableBlockEntity t) {
        return t.toInitialChunkDataNbt().toString() + (client.world.getTime() - t.animStart > 44);
    }

    @Override
    protected void init() {
        itemButtons.clear();
        itemTypes.clear();
        TableBlockEntity t = PeluruClient.table();
        if (t == null) return;
        seen = signature(t);
        int me = PeluruClient.me(t), cx = width / 2;
        if (me < 0) return;
        add("Keluar", width - 58, 6, 52, true, () -> send(TableBlockEntity.QUIT, 0, 0));
        if (t.phase == TableBlockEntity.LOBBY) {
            add("+ Bot", cx - 104, height - 40, 100, t.seats.size() < 8, () -> send(TableBlockEntity.ADD_BOT, 0, 0));
            add("Mulai", cx + 4, height - 40, 100, t.seats.size() >= 2, () -> send(TableBlockEntity.START, 0, 0));
            return;
        }
        if (t.phase != TableBlockEntity.PLAY) return;
        boolean mine = t.turn == me;
        if (target < 0 || target >= t.seats.size() || target == me || t.seats.get(target).hp <= 0) {
            target = -1;
            for (int i = 0; i < t.seats.size(); i++)
                if (i != me && t.seats.get(i).hp > 0) { target = i; break; }
        }
        int row = 0;
        for (int i = 0; i < t.seats.size(); i++) {
            if (i == me || t.seats.get(i).hp <= 0) continue;
            int index = i;
            String name = (i == target ? "> " : "") + t.seats.get(i).name;
            add(textRenderer.trimToWidth(name, 80), width - 92, 32 + row++ * 22, 86, true, () -> { target = index; clearAndInit(); });
        }
        add("Tembak diri", cx - 124, height - 26, 120, mine, () -> send(TableBlockEntity.SHOOT, 0, me));
        add("Tembak target", cx + 4, height - 26, 120, mine && target >= 0, () -> send(TableBlockEntity.SHOOT, 0, target));
        int steal = mine ? t.stealSeat() : -1;
        List<Integer> items = t.seats.get(steal >= 0 ? steal : me).items;
        for (int i = 0; i < items.size(); i++) {
            int index = i, type = items.get(i);
            itemButtons.add(add(LABEL[type], cx - 99 + (i % 3) * 68, height - 72 + (i / 3) * 22, 62,
                    mine && !(steal >= 0 && type == 7), () -> send(TableBlockEntity.USE, index, target)));
            itemTypes.add(type);
        }
    }

    @Override
    public void tick() {
        TableBlockEntity t = PeluruClient.table();
        if (t == null) { close(); return; }
        if (!signature(t).equals(seen)) clearAndInit();
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        super.render(c, mouseX, mouseY, delta);
        for (int i = 0; i < itemButtons.size(); i++) {
            if (!itemButtons.get(i).isHovered()) continue;
            int type = itemTypes.get(i), y = height - 112;
            c.fill(width / 2 - 125, y, width / 2 + 125, y + 30, 0xD0000000);
            c.drawCenteredTextWithShadow(textRenderer, LABEL[type], width / 2, y + 4, 0xFFFFFF);
            c.drawCenteredTextWithShadow(textRenderer, HELP[type], width / 2, y + 17, 0xBBBBBB);
        }
    }

    @Override
    public boolean shouldPause() { return false; }
}
