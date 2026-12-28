package id.gw.peluru;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Ruangan bata gelap. Menimpa area 15x7x15 di sekitar pemain. */
public class Arena {
    public static void build(ServerWorld w, BlockPos c) {
        for (int x = -7; x <= 7; x++)
            for (int z = -7; z <= 7; z++)
                for (int y = -1; y <= 5; y++) {
                    BlockState s = Blocks.AIR.getDefaultState();
                    if (y == -1) s = Blocks.DARK_OAK_PLANKS.getDefaultState();
                    else if (y == 5) s = Blocks.DEEPSLATE_TILES.getDefaultState();
                    else if (Math.abs(x) == 7 || Math.abs(z) == 7) s = Blocks.DEEPSLATE_BRICKS.getDefaultState();
                    w.setBlockState(c.add(x, y, z), s);
                }
        w.setBlockState(c.add(0, 5, 0), Blocks.SHROOMLIGHT.getDefaultState());
        w.setBlockState(c, Peluru.TABLE.getDefaultState());
    }
}
