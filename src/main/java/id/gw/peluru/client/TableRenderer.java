package id.gw.peluru.client;

import id.gw.peluru.Peluru;
import id.gw.peluru.TableBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.*;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

public class TableRenderer implements BlockEntityRenderer<TableBlockEntity> {
    private static final Identifier TABLE = Peluru.id("textures/block/meja_bulat.png");
    private static final Identifier WHITE = Peluru.id("textures/block/white.png");

    public TableRenderer(BlockEntityRendererFactory.Context ctx) {}

    @Override
    public boolean rendersOutsideBoundingBox(TableBlockEntity t) { return true; }

    private static float smooth(float x) {
        x = MathHelper.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float sx(int seatPos) { return (float) Math.sin(seatPos * Math.PI / 4); }
    private static float sz(int seatPos) { return (float) Math.cos(seatPos * Math.PI / 4); }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z,
                               float u, float v, int argb, int light) {
        vc.vertex(m, x, y, z).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24)
                .texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(n, 0, 1, 0).next();
    }

    private static void quad(MatrixStack ms, VertexConsumer vc, int argb, int light, float[][] p) {
        Matrix4f m = ms.peek().getPositionMatrix();
        Matrix3f n = ms.peek().getNormalMatrix();
        for (float[] q : p) vertex(vc, m, n, q[0], q[1], q[2], q[3], q[4], argb, light);
    }

    private static void box(MatrixStack ms, VertexConsumerProvider v, float x0, float y0, float z0,
                            float x1, float y1, float z1, int argb, int light) {
        VertexConsumer vc = v.getBuffer(RenderLayer.getEntityCutoutNoCull(WHITE));
        float[][][] faces = {
            {{x0,y1,z0},{x0,y1,z1},{x1,y1,z1},{x1,y1,z0}}, {{x0,y0,z0},{x1,y0,z0},{x1,y0,z1},{x0,y0,z1}},
            {{x0,y0,z0},{x0,y1,z0},{x1,y1,z0},{x1,y0,z0}}, {{x0,y0,z1},{x1,y0,z1},{x1,y1,z1},{x0,y1,z1}},
            {{x0,y0,z0},{x0,y0,z1},{x0,y1,z1},{x0,y1,z0}}, {{x1,y0,z0},{x1,y1,z0},{x1,y1,z1},{x1,y0,z1}}};
        for (float[][] f : faces) {
            float[][] p = new float[4][];
            for (int i = 0; i < 4; i++) p[i] = new float[]{f[i][0], f[i][1], f[i][2], 0, 0};
            quad(ms, vc, argb, light, p);
        }
    }

    private static void tableTop(MatrixStack ms, VertexConsumerProvider v, int light) {
        int sides = 32;
        float r = 2.15f;
        VertexConsumer vc = v.getBuffer(RenderLayer.getEntityCutoutNoCull(TABLE));
        for (int i = 0; i < sides; i++) {
            float a = (float) (i * Math.PI * 2 / sides), b = (float) ((i + 1) * Math.PI * 2 / sides);
            float ax = MathHelper.sin(a), az = MathHelper.cos(a), bx = MathHelper.sin(b), bz = MathHelper.cos(b);
            float[] c = {0, 1.02f, 0, .5f, .5f};
            quad(ms, vc, 0xFFFFFFFF, light, new float[][]{c, {ax * r, 1.02f, az * r, .5f + ax / 2, .5f + az / 2},
                    {bx * r, 1.02f, bz * r, .5f + bx / 2, .5f + bz / 2}, c});
        }
        VertexConsumer rim = v.getBuffer(RenderLayer.getEntityCutoutNoCull(WHITE));
        for (int i = 0; i < sides; i++) {
            float a = (float) (i * Math.PI * 2 / sides), b = (float) ((i + 1) * Math.PI * 2 / sides);
            float ax = MathHelper.sin(a) * r, az = MathHelper.cos(a) * r, bx = MathHelper.sin(b) * r, bz = MathHelper.cos(b) * r;
            quad(ms, rim, 0xFF2A1610, light, new float[][]{{ax, .82f, az, 0, 0}, {bx, .82f, bz, 0, 0},
                    {bx, 1.08f, bz, 0, 0}, {ax, 1.08f, az, 0, 0}});
        }
    }

    private void item(TableBlockEntity t, Item item, MatrixStack m, VertexConsumerProvider v, int light) {
        MinecraftClient.getInstance().getItemRenderer().renderItem(new ItemStack(item), ModelTransformationMode.NONE,
                light, OverlayTexture.DEFAULT_UV, m, v, t.getWorld(), 0);
    }

    private static void label(MatrixStack m, VertexConsumerProvider v, String text, float y, int color) {
        TextRenderer f = MinecraftClient.getInstance().textRenderer;
        f.draw(text, -f.getWidth(text) / 2f, y, color, false, m.peek().getPositionMatrix(), v,
                TextRenderer.TextLayerType.NORMAL, 0, 0xF000F0);
    }

    @Override
    public void render(TableBlockEntity t, float tickDelta, MatrixStack m, VertexConsumerProvider v, int unused, int overlay) {
        if (t.getWorld() == null) return;
        int light = WorldRenderer.getLightmapCoordinates(t.getWorld(), t.getPos().up());
        float age = t.getWorld().getTime() - t.animStart + tickDelta;
        float time = t.getWorld().getTime() + tickDelta;
        m.push();
        m.translate(0.5, 0, 0.5);
        tableTop(m, v, light);

        // lampu gantung + sorot cahaya
        box(m, v, -.02f, 3.5f, -.02f, .02f, 5f, .02f, 0xFF111111, light);
        box(m, v, -.45f, 3.35f, -.45f, .45f, 3.5f, .45f, 0xFF20262A, light);
        box(m, v, -.3f, 3.32f, -.3f, .3f, 3.35f, .3f, 0xFFFFF0C8, 0xF000F0);
        VertexConsumer beam = v.getBuffer(RenderLayer.getEntityTranslucent(WHITE));
        for (int i = 0; i < 16; i++) {
            float a = (float) (i * Math.PI / 8), b = (float) ((i + 1) * Math.PI / 8);
            quad(m, beam, 0x10FFE8B0, 0xF000F0, new float[][]{
                    {MathHelper.sin(a) * .3f, 3.32f, MathHelper.cos(a) * .3f, 0, 0},
                    {MathHelper.sin(b) * .3f, 3.32f, MathHelper.cos(b) * .3f, 0, 0},
                    {MathHelper.sin(b) * 2f, 1.05f, MathHelper.cos(b) * 2f, 0, 0},
                    {MathHelper.sin(a) * 2f, 1.05f, MathHelper.cos(a) * 2f, 0, 0}});
        }

        for (int i = 0; i < t.seats.size(); i++) {
            var s = t.seats.get(i);
            boolean dead = t.phase != TableBlockEntity.LOBBY && s.hp <= 0;
            m.push();
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(s.pos * 45)); // +Z = arah kursi
            box(m, v, -.35f, 0, 2.55f, .35f, .45f, 3.0f, 0xFF3A2216, light);   // kursi
            box(m, v, -.35f, .45f, 2.93f, .35f, 1.3f, 3.0f, 0xFF3A2216, light);
            // monitor nyawa di samping kursi
            box(m, v, .72f, 0, 2.32f, .78f, 1.15f, 2.38f, 0xFF222222, light);
            box(m, v, .42f, 1.15f, 2.27f, 1.08f, 1.55f, 2.45f, 0xFFB8B8AA, light);
            box(m, v, .46f, 1.19f, 2.255f, 1.04f, 1.51f, 2.27f, dead ? 0xFF1A0505 : 0xFF05180C, 0xF000F0);
            m.push();
            m.translate(.75, 1.47, 2.25);
            m.scale(-.008f, -.008f, .008f); // teks menghadap ke tengah meja
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180));
            m.scale(-1, 1, -1);
            label(m, v, s.name, 0, 0xFF55FF88);
            label(m, v, dead ? "FLATLINE" : "|".repeat(Math.max(0, s.hp)), 14, dead ? 0xFFFF4444 : 0xFF55FF88);
            m.pop();
            // item di depan pemain
            for (int k = 0; k < s.items.size(); k++) {
                m.push();
                m.translate((k % 3 - 1) * .34f, 1.05f, 1.75f - (k / 3) * .36f);
                m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-90));
                m.scale(.32f, .32f, .32f);
                item(t, Peluru.TOOLS[s.items.get(k)], m, v, light);
                m.pop();
            }
            if (s.id == null && !dead) { // bot: topeng melayang
                m.push();
                m.translate(0, 1.35f + MathHelper.sin(time * .07f + i) * .04f, 2.75f);
                m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180));
                m.scale(1.2f, 1.2f, 1.2f);
                item(t, Peluru.MASK, m, v, light);
                m.pop();
            }
            m.pop();
        }

        gun(t, m, v, light, age);

        // peluru disebar di meja saat reload
        if (t.anim == TableBlockEntity.ANIM_LOAD && age < 70) {
            int n = t.liveCount + t.blankCount;
            for (int i = 0; i < n; i++) {
                float drop = smooth((age - i * 3) / 10);
                if (drop <= 0 || age > 58) continue;
                m.push();
                m.translate(MathHelper.sin(i * 2.4f) * (.25f + i * .08f), 1.09f + (1 - drop) * .8f, MathHelper.cos(i * 2.4f) * (.25f + i * .08f));
                m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(i * 67));
                m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(90));
                m.scale(.27f, .27f, .27f);
                item(t, i < t.liveCount ? Peluru.LIVE : Peluru.BLANK, m, v, light);
                m.pop();
            }
        }

        // item dipakai
        if (t.anim == TableBlockEntity.ANIM_ITEM && age < 20 && t.animSeat < t.seats.size()) {
            int p = t.seats.get(t.animSeat).pos;
            float sc = .5f * (1 - smooth((age - 14) / 6));
            m.push();
            m.translate(sx(p) * 1.5f, 1.2f + smooth(age / 10) * .4f, sz(p) * 1.5f);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(age * 18));
            m.scale(sc, sc, sc);
            item(t, Peluru.TOOLS[t.animItem], m, v, light);
            m.pop();
        }
        m.pop();
    }

    private void gun(TableBlockEntity t, MatrixStack m, VertexConsumerProvider v, int light, float age) {
        float x = 0, y = 1.12f, z = 0, yaw = 90, kick = 0, roll = 90;
        if (t.phase == TableBlockEntity.PLAY && t.turn < t.seats.size()) { // di tangan pemain yang jalan
            int p = t.seats.get(t.turn).pos;
            x = sx(p) * 1.9f; y = 1.3f; z = sz(p) * 1.9f; yaw = p * 45 + 90; roll = 0;
        }
        boolean shooting = t.anim == TableBlockEntity.ANIM_SHOOT && age < 44
                && t.animSeat < t.seats.size() && t.animTarget < t.seats.size();
        if (shooting) {
            int a = t.seats.get(t.animSeat).pos, b = t.seats.get(t.animTarget).pos;
            boolean self = t.animSeat == t.animTarget;
            float radius = self ? 1.4f : 1.9f;
            x = sx(a) * radius; y = 1.55f; z = sz(a) * radius; roll = 0;
            float dx = self ? sx(a) : sx(b) - sx(a), dz = self ? sz(a) : sz(b) - sz(a);
            float aim = (float) Math.toDegrees(Math.atan2(-dx, -dz));
            yaw = MathHelper.lerpAngleDegrees(smooth(age / 14), a * 45 + 90, aim);
            if (t.animLive && age >= 24) {
                kick = (float) Math.exp(-(age - 24) / 3);
                if (age < 28) { // kilatan moncong
                    m.push();
                    m.translate(x, y, z);
                    m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));
                    box(m, v, -.12f, -.12f, -1.0f, .12f, .12f, -.72f, 0xFFFFD050, 0xF000F0);
                    m.pop();
                }
            }
        }
        m.push();
        m.translate(x, y, z);
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));
        m.translate(0, 0, kick * .25);
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(kick * 28));
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(roll));
        item(t, Peluru.SHOTGUN, m, v, light);
        m.pop();

        float p = (age - (t.anim == TableBlockEntity.ANIM_SHOOT ? 28 : 0)) / 16;
        if ((t.anim == TableBlockEntity.ANIM_SHOOT || t.anim == TableBlockEntity.ANIM_EJECT) && p > 0 && p < 1
                && t.animSeat < t.seats.size()) {
            int a = t.seats.get(t.animSeat).pos;
            m.push();
            m.translate(sx(a) * 1.6f + sz(a) * p * .6f, 1.4f + Math.sin(p * Math.PI) * .4f - p * .3f, sz(a) * 1.6f - sx(a) * p * .6f);
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(p * 720));
            m.scale(.25f, .25f, .25f);
            item(t, t.animLive ? Peluru.LIVE : Peluru.BLANK, m, v, light);
            m.pop();
        }
    }
}
