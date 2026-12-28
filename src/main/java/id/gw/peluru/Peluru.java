package id.gw.peluru;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.CommandManager;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

public class Peluru implements ModInitializer {
    public static final Identifier STATE = id("state");
    public static final Identifier ACTION = id("action");
    // urutan ini dipakai sebagai nomor item di seluruh mod
    public static final String[] NAMES = {"kaca", "bir", "gergaji", "borgol", "rokok", "pembalik", "telepon", "adrenalin", "obat"};
    public static final Item[] TOOLS = new Item[NAMES.length];
    public static Item SHOTGUN, MASK, LIVE, BLANK;
    public static Block TABLE;
    public static BlockEntityType<TableBlockEntity> TABLE_ENTITY;

    public static Identifier id(String path) { return new Identifier("peluru", path); }

    private static Item item(String name) {
        return Registry.register(Registries.ITEM, id(name), new Item(new Item.Settings()));
    }

    @Override
    public void onInitialize() {
        TABLE = Registry.register(Registries.BLOCK, id("meja"),
                new TableBlock(AbstractBlock.Settings.copy(Blocks.OAK_PLANKS).nonOpaque()));
        Item tableItem = Registry.register(Registries.ITEM, id("meja"), new BlockItem(TABLE, new Item.Settings()));
        TABLE_ENTITY = Registry.register(Registries.BLOCK_ENTITY_TYPE, id("meja"),
                FabricBlockEntityTypeBuilder.create(TableBlockEntity::new, TABLE).build());
        SHOTGUN = item("shotgun");
        MASK = item("topeng");
        LIVE = item("peluru_asli");
        BLANK = item("peluru_kosong");
        for (int i = 0; i < NAMES.length; i++) TOOLS[i] = item(NAMES[i]);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(e -> e.add(tableItem));

        ServerPlayNetworking.registerGlobalReceiver(ACTION, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            int action = buf.readVarInt(), arg = buf.readVarInt(), target = buf.readVarInt();
            server.execute(() -> {
                if (player.squaredDistanceTo(pos.toCenterPos()) > 100) return;
                if (player.getWorld().getBlockEntity(pos) instanceof TableBlockEntity table) table.act(player, action, arg, target);
            });
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(
                CommandManager.literal("peluru").then(CommandManager.literal("arena")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> {
                            Arena.build(ctx.getSource().getWorld(), BlockPos.ofFloored(ctx.getSource().getPosition()));
                            return 1;
                        }))));
    }
}
