package id.gw.peluru.client;

import id.gw.peluru.Peluru;
import id.gw.peluru.TableBlockEntity;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

public class PeluruClient implements ClientModInitializer {
    static BlockPos pos;
    static String note = "";
    private static boolean wasMyTurn;

    static TableBlockEntity table() {
        MinecraftClient c = MinecraftClient.getInstance();
        return pos != null && c.world != null && c.world.getBlockEntity(pos) instanceof TableBlockEntity t ? t : null;
    }

    static int me(TableBlockEntity t) { return t.indexOf(MinecraftClient.getInstance().player.getUuid()); }

    @Override
    public void onInitializeClient() {
        BlockEntityRendererFactories.register(Peluru.TABLE_ENTITY, TableRenderer::new);
        KeyBinding menu = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.peluru.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.misc"));
        ClientPlayNetworking.registerGlobalReceiver(Peluru.STATE, (client, handler, buf, sender) -> {
            BlockPos p = buf.readBlockPos();
            int seat = buf.readVarInt();
            String text = buf.readString();
            boolean open = buf.readBoolean();
            client.execute(() -> {
                pos = seat < 0 ? null : p;
                note = text;
                if (seat < 0 && client.currentScreen instanceof TableScreen) client.setScreen(null);
                if (open && client.currentScreen == null) client.setScreen(new TableScreen());
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> pos = null);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            TableBlockEntity t = table();
            boolean mine = t != null && client.player != null && t.phase == TableBlockEntity.PLAY && t.turn == me(t);
            while (menu.wasPressed())
                if (t != null && client.currentScreen == null) client.setScreen(new TableScreen());
            if (mine && !wasMyTurn && client.currentScreen == null) client.setScreen(new TableScreen());
            wasMyTurn = mine;
        });
        HudRenderCallback.EVENT.register(Hud::render);
    }
}
