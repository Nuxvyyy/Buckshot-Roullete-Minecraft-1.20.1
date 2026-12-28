package id.gw.peluru.client;

import id.gw.peluru.TableBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** Scoreboard hijau ala monitor + kotak giliran di bawah. */
public class Hud {
    // petir pixel 5x9: {x, y, lebar}
    private static final int[][] BOLT = {{3,0,2},{2,1,2},{1,2,2},{0,3,4},{2,4,2},{1,5,2},{1,6,1},{0,7,2},{0,8,1}};

    private static void bolt(DrawContext c, int x, int y, int color) {
        for (int[] r : BOLT) c.fill(x + r[0], y + r[1], x + r[0] + r[2], y + r[1] + 1, color);
    }

    static void render(DrawContext c, float delta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        TableBlockEntity t = PeluruClient.table();
        if (t == null || mc.player == null || mc.options.hudHidden) return;
        TextRenderer f = mc.textRenderer;
        int w = c.getScaledWindowWidth(), h = c.getScaledWindowHeight();
        int height = 18 + t.seats.size() * 11;
        c.fill(5, 5, 137, 5 + height, 0xC0001408);
        c.drawBorder(5, 5, 132, height, 0xFF2E6B44);
        String title = t.phase == TableBlockEntity.LOBBY ? "LOBBY " + t.seats.size() + "/8" : "ROUND " + t.round + " OF 3";
        c.drawTextWithShadow(f, title, 10, 9, 0x55FF88);
        for (int i = 0; i < t.seats.size(); i++) {
            var s = t.seats.get(i);
            int y = 21 + i * 11;
            boolean active = t.phase == TableBlockEntity.PLAY && i == t.turn;
            if (active) c.fill(7, y - 2, 135, y + 9, 0x8022884A);
            boolean dead = t.phase != TableBlockEntity.LOBBY && s.hp <= 0;
            c.drawTextWithShadow(f, f.trimToWidth((active ? "> " : "  ") + s.name, 72), 10, y, dead ? 0x888888 : 0xFFFFFF);
            if (dead) c.drawTextWithShadow(f, "FLATLINE", 85, y, 0xFF5555);
            else if (t.phase != TableBlockEntity.LOBBY)
                for (int k = 0; k < t.maxHp; k++) bolt(c, 108 + k * 7, y - 1, k < s.hp ? 0xFF55FF88 : 0xFF1F4A2E);
        }

        if (t.phase != TableBlockEntity.LOBBY && t.turn < t.seats.size() && mc.currentScreen == null) {
            var s = t.seats.get(t.turn);
            boolean over = t.phase == TableBlockEntity.OVER;
            int y = h - 90;
            c.fill(w / 2 - 110, y, w / 2 + 110, y + 34, 0xB0000000);
            c.drawCenteredTextWithShadow(f, over ? "GAME SELESAI" : s.name + "'s turn", w / 2, y + 4, 0xFFFFFF);
            String line = t.log.isEmpty() ? "" : t.log.get(t.log.size() - 1);
            c.drawCenteredTextWithShadow(f, line, w / 2, y + 16, 0xBBBBBB);
            float left = Math.max(0, Math.min(1, (t.turnEnd - mc.world.getTime()) / (float) TableBlockEntity.TURN_TICKS));
            if (!over) c.fill(w / 2 - 50, y + 29, w / 2 - 50 + (int) (100 * left), y + 31, 0xFFCFC8A8);
        }
        if (!PeluruClient.note.isEmpty())
            c.drawCenteredTextWithShadow(f, PeluruClient.note, w / 2, 14, 0xFFE070);
    }
}
